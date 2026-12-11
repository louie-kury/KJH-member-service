package com.kjh.member.profile.application.domain.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

class ProfileServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T00:00:00Z");
    private final ProfileStorePort profiles = mock(ProfileStorePort.class);
    private final OutboxStorePort outbox = mock(OutboxStorePort.class);
    private final ProfileService service = new ProfileService(profiles, outbox,
            new StoreTransactions(TransactionOperations.withoutTransaction()), Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID accountId = UUID.randomUUID();
    private final ProfileChanges changes = new ProfileChanges(null, true, "반가워", false);

    @Test
    void newProfileRecordsCreatedSnapshot() {
        Nickname nickname = new Nickname("철수");
        when(profiles.createIfAbsent(accountId, nickname)).thenReturn(true);
        service.create(accountId, nickname);
        assertEvent("member.profile.created", snapshot("철수", null));
    }

    @Test
    void memberStatusReturnsStoredStatusOrNotFound() {
        when(profiles.findStatus(accountId)).thenReturn(Optional.of(MemberStatus.WITHDRAWN), Optional.empty());
        assertEquals(MemberStatus.WITHDRAWN, service.status(accountId));
        var missing = assertThrows(ProfileException.class, () -> service.status(accountId));
        assertEquals(ProfileException.Reason.MEMBER_NOT_FOUND, missing.reason());
    }

    @Test
    void existingProfileRecordsNoEvent() {
        Nickname nickname = new Nickname("철수");
        when(profiles.createIfAbsent(accountId, nickname)).thenReturn(false);
        service.create(accountId, nickname);
        verify(outbox, never()).append(any());
    }

    @Test
    void changedProfileRecordsUpdatedSnapshot() {
        when(profiles.find(accountId)).thenReturn(Optional.of(new Profile(accountId, "철수", "안녕", null)));
        when(profiles.update(accountId, changes))
                .thenReturn(Optional.of(new Profile(accountId, "철수", "반가워", null)));
        service.update(accountId, changes);
        assertEvent("member.profile.updated", snapshot("철수", "반가워"));
    }

    @Test
    void unchangedProfileRecordsNoEvent() {
        Profile same = new Profile(accountId, "철수", "안녕", null);
        when(profiles.find(accountId)).thenReturn(Optional.of(same));
        when(profiles.update(accountId, changes)).thenReturn(Optional.of(same));
        service.update(accountId, changes);
        verify(outbox, never()).append(any());
    }

    private void assertEvent(String eventType, Map<String, Object> payload) {
        ArgumentCaptor<OutboxEvent> event = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).append(event.capture());
        assertEquals(eventType, event.getValue().eventType());
        assertEquals(accountId, event.getValue().aggregateUuid());
        assertEquals(payload, event.getValue().payload());
        assertEquals(NOW, event.getValue().occurredAt());
    }

    // Absent fields are sent as null so consumers can overwrite their whole snapshot.
    private static Map<String, Object> snapshot(String nickname, String statusMessage) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("nickname", nickname);
        payload.put("statusMessage", statusMessage);
        payload.put("profileImageUrl", null);
        return payload;
    }
}
