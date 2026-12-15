package com.kjh.member.outbox.adapter.out.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class KafkaOutboxRelayTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-10T04:40:19.529Z");
    private final OutboxStorePort outbox = mock(OutboxStorePort.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final KafkaAdmin admin = mock(KafkaAdmin.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final KafkaOutboxRelay relay = new KafkaOutboxRelay(outbox, kafka, admin, json);

    {
        when(admin.initialize()).thenReturn(true);
    }

    @Test
    void relayIsNotCreatedUnlessExplicitlyEnabled() {
        relayContext().run(context -> {
            assertEquals(0, context.getBeanNamesForType(KafkaOutboxRelay.class).length);
            verifyNoInteractions(outbox);
            verify(kafka, never()).send(anyString(), anyString(), anyString());
            verify(admin, never()).initialize();
        });
    }

    @Test
    void onlyEnabledInstancePublishesAndCompletesSharedOutboxEvents() {
        UUID accountId = UUID.randomUUID();
        OutboxEvent event = event("member.profile.updated", accountId);
        when(outbox.findUnpublished(eq(100), any())).thenReturn(List.of(event), List.of());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acknowledged());

        relayContext().withPropertyValues("member.outbox.relay.enabled=false").run(development -> {
            assertEquals(0, development.getBeanNamesForType(KafkaOutboxRelay.class).length);
            verifyNoInteractions(outbox);
            verify(kafka, never()).send(anyString(), anyString(), anyString());
            verify(admin, never()).initialize();

            relayContext().withPropertyValues("member.outbox.relay.enabled=true").run(production -> {
                production.getBean(KafkaOutboxRelay.class).relay();

                verify(kafka).send(eq("member.profile.v1"), eq(accountId.toString()), anyString());
                verify(outbox).markPublished(eq(event.eventId()), any());
            });
        });
    }

    private ApplicationContextRunner relayContext() {
        return new ApplicationContextRunner()
                .withUserConfiguration(KafkaOutboxRelay.class)
                .withBean(OutboxStorePort.class, () -> outbox)
                .withBean(KafkaTemplate.class, () -> kafka)
                .withBean(KafkaAdmin.class, () -> admin)
                .withBean(ObjectMapper.class, () -> json);
    }

    @Test
    void photoReleaseWaitsForTopicConfigurationAndRetriesTheSameEnvelope() {
        UUID accountId = UUID.randomUUID();
        UUID attachmentId = UUID.randomUUID();
        OutboxEvent release = OutboxEvent.create("member.photo.released", accountId,
                Map.of("attachmentId", attachmentId.toString(), "releasedAt", OCCURRED_AT.toString()), OCCURRED_AT);
        when(admin.initialize()).thenReturn(false, true);
        when(outbox.findUnpublished(eq(100), any()))
                .thenReturn(List.of(release), List.of(), List.of(release), List.of(), List.of(release), List.of());
        when(kafka.send(eq("member.photo.v1"), eq(accountId.toString()), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")), acknowledged());

        relay.relay();
        verify(kafka, never()).send(anyString(), anyString(), anyString());
        relay.relay();
        verify(outbox, never()).markPublished(eq(release.eventId()), any());
        relay.relay();

        ArgumentCaptor<String> values = ArgumentCaptor.forClass(String.class);
        verify(kafka, times(2)).send(eq("member.photo.v1"), eq(accountId.toString()), values.capture());
        assertEquals(values.getAllValues().get(0), values.getAllValues().get(1));
        JsonNode envelope = json.readTree(values.getValue());
        assertEquals(release.eventId().toString(), envelope.get("eventId").asString());
        assertEquals(accountId.toString(), envelope.get("aggregateUuid").asString());
        assertEquals(attachmentId.toString(), envelope.get("payload").get("attachmentId").asString());
        assertEquals(OCCURRED_AT.toString(), envelope.get("payload").get("releasedAt").asString());
        verify(outbox).markPublished(eq(release.eventId()), any());
    }

    @Test
    void publishesEnvelopeKeyedByAggregateAndMarksItPublished() {
        UUID accountId = UUID.randomUUID();
        OutboxEvent event = event("member.profile.updated", accountId);
        when(outbox.findUnpublished(eq(100), any())).thenReturn(List.of(event), List.of());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acknowledged());

        relay.relay();

        ArgumentCaptor<String> value = ArgumentCaptor.forClass(String.class);
        verify(kafka).send(eq("member.profile.v1"), eq(accountId.toString()), value.capture());
        JsonNode envelope = json.readTree(value.getValue());
        assertEquals(event.eventId().toString(), envelope.get("eventId").asString());
        assertEquals("member.profile.updated", envelope.get("eventType").asString());
        assertEquals(accountId.toString(), envelope.get("aggregateUuid").asString());
        assertEquals("2026-12-10T04:40:19.529Z", envelope.get("occurredAt").asString());
        assertEquals("철수", envelope.get("payload").get("nickname").asString());
        verify(outbox).markPublished(eq(event.eventId()), any());
    }

    @Test
    void failedEventHoldsBackLaterEventsOfTheSameAggregateOnly() {
        UUID blocked = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        OutboxEvent first = event("member.follow.followed", blocked);
        OutboxEvent second = event("member.follow.unfollowed", blocked);
        OutboxEvent unrelated = event("member.follow.followed", other);
        when(outbox.findUnpublished(eq(100), any())).thenReturn(List.of(first, second, unrelated), List.of());
        when(kafka.send(anyString(), eq(blocked.toString()), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));
        when(kafka.send(anyString(), eq(other.toString()), anyString())).thenReturn(acknowledged());

        relay.relay();

        verify(kafka).send(anyString(), eq(blocked.toString()), anyString());
        verify(outbox, never()).markPublished(eq(first.eventId()), any());
        verify(outbox, never()).markPublished(eq(second.eventId()), any());
        verify(outbox).markPublished(eq(unrelated.eventId()), any());
    }

    @Test
    void stuckFirstPageDoesNotHideLaterAggregates() {
        List<OutboxEvent> stuck = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            stuck.add(event("member.follow.followed", UUID.randomUUID()));
        }
        OutboxEvent later = event("member.profile.updated", UUID.randomUUID());
        when(outbox.findUnpublished(eq(100), any())).thenReturn(stuck, List.of(later), List.of());
        when(kafka.send(eq("member.follow.v1"), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("not authorized")));
        when(kafka.send(eq("member.profile.v1"), anyString(), anyString())).thenReturn(acknowledged());

        relay.relay();

        verify(outbox, atLeastOnce()).findUnpublished(eq(100), argThat(excluded -> excluded.size() == 100
                && stuck.stream().allMatch(event -> excluded.contains(event.aggregateUuid()))));
        verify(outbox).markPublished(eq(later.eventId()), any());
        verify(outbox, never()).markPublished(eq(stuck.get(0).eventId()), any());
    }

    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void busyAggregateUsesItsQuotaAndLetsOthersPublish() {
        UUID busy = UUID.randomUUID();
        OutboxEvent other = event("member.profile.updated", UUID.randomUUID());
        AtomicBoolean otherPending = new AtomicBoolean(true);
        // The busy aggregate always has a fresh page of new events until it is skipped.
        when(outbox.findUnpublished(eq(100), any())).thenAnswer(invocation -> {
            Set<UUID> skipped = invocation.getArgument(1);
            if (!skipped.contains(busy)) {
                List<OutboxEvent> page = new ArrayList<>();
                for (int i = 0; i < 100; i++) {
                    page.add(event("member.profile.updated", busy));
                }
                return page;
            }
            return otherPending.getAndSet(false) ? List.of(other) : List.of();
        });
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acknowledged());

        relay.relay();

        verify(kafka, times(100)).send(anyString(), eq(busy.toString()), anyString());
        verify(outbox).markPublished(eq(other.eventId()), any());
    }

    @Test
    void unconfiguredTopicsHoldProfileEventsAndTheirAggregateButPublishOthers() {
        UUID withdrawn = UUID.randomUUID();
        UUID follower = UUID.randomUUID();
        OutboxEvent profile = event("member.profile.withdrawn", withdrawn);
        OutboxEvent laterFollow = event("member.follow.unfollowed", withdrawn);
        OutboxEvent otherFollow = event("member.follow.followed", follower);
        when(admin.initialize()).thenReturn(false);
        when(outbox.findUnpublished(eq(100), any())).thenReturn(List.of(profile, laterFollow, otherFollow), List.of());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acknowledged());

        relay.relay();

        verify(kafka, never()).send(anyString(), eq(withdrawn.toString()), anyString());
        verify(outbox, never()).markPublished(eq(profile.eventId()), any());
        verify(outbox).markPublished(eq(otherFollow.eventId()), any());
    }

    @Test
    void failedTopicConfigurationAfterStartupHoldsProfileAggregateAndResumesInOrderNextRun() {
        UUID withdrawn = UUID.randomUUID();
        UUID follower = UUID.randomUUID();
        OutboxEvent profile = event("member.profile.withdrawn", withdrawn);
        OutboxEvent laterFollow = event("member.follow.unfollowed", withdrawn);
        OutboxEvent otherFollow = event("member.follow.followed", follower);
        when(admin.initialize()).thenThrow(new IllegalStateException("Could not configure topics")).thenReturn(true);
        when(outbox.findUnpublished(eq(100), any())).thenReturn(List.of(profile, laterFollow, otherFollow), List.of(),
                List.of(profile, laterFollow), List.of());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acknowledged());

        relay.relay();

        verify(outbox).markPublished(eq(otherFollow.eventId()), any());
        verify(kafka, never()).send(anyString(), eq(withdrawn.toString()), anyString());

        relay.relay();

        var order = inOrder(kafka);
        order.verify(kafka).send(eq("member.profile.v1"), eq(withdrawn.toString()), anyString());
        order.verify(kafka).send(eq("member.follow.v1"), eq(withdrawn.toString()), anyString());
        verify(outbox).markPublished(eq(profile.eventId()), any());
        verify(outbox).markPublished(eq(laterFollow.eventId()), any());
    }

    @Test
    void heldProfileEventIsPublishedOnceTopicsAreConfiguredWithoutRestart() {
        UUID accountId = UUID.randomUUID();
        OutboxEvent profile = event("member.profile.withdrawn", accountId);
        when(admin.initialize()).thenReturn(false, true);
        when(outbox.findUnpublished(eq(100), any()))
                .thenReturn(List.of(profile), List.of(), List.of(profile), List.of());
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(acknowledged());

        relay.relay();
        verify(kafka, never()).send(anyString(), anyString(), anyString());
        relay.relay();
        relay.relay();

        verify(kafka).send(eq("member.profile.v1"), eq(accountId.toString()), anyString());
        verify(outbox).markPublished(eq(profile.eventId()), any());
        verify(admin, times(2)).initialize();
    }

    private static OutboxEvent event(String eventType, UUID aggregateUuid) {
        return OutboxEvent.create(eventType, aggregateUuid, Map.of("nickname", "철수"), OCCURRED_AT);
    }

    private static CompletableFuture<SendResult<String, String>> acknowledged() {
        return CompletableFuture.completedFuture(null);
    }
}
