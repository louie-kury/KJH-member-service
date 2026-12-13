package com.kjh.member.follow.application.domain.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionOperations;

class FollowServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T00:00:00Z");
    private final FollowStorePort follows = mock(FollowStorePort.class);
    private final ProfileStorePort profiles = mock(ProfileStorePort.class);
    private final OutboxStorePort outbox = mock(OutboxStorePort.class);
    private final FollowService service = new FollowService(follows, profiles, outbox,
            new StoreTransactions(TransactionOperations.withoutTransaction()), Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID followerId = UUID.randomUUID();
    private final UUID followingId = UUID.randomUUID();

    @Test
    void followsExistingMembersWithAccountUuidsAndUtcCreationTime() {
        existingProfiles();
        Follow follow = new Follow(followerId, followingId, NOW);
        when(follows.createPending(eq(follow), any())).thenReturn(true);
        when(follows.confirm(eq(followerId), eq(followingId), any())).thenReturn(true);
        assertTrue(service.follow(followerId, followingId));
        var order = inOrder(follows);
        order.verify(follows).createPending(eq(follow), any());
        order.verify(follows).confirm(eq(followerId), eq(followingId), any());
        assertFollowEvent("member.follow.followed");
    }

    @Test
    void handleEntryPointsResolveOwnHandleAndTarget() {
        existingProfiles();
        Handle mine = handleOf(followerId);
        Handle target = handleOf(followingId);
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true);
        when(follows.confirm(eq(followerId), eq(followingId), any())).thenReturn(true);
        when(follows.delete(followerId, followingId)).thenReturn(true);
        assertTrue(service.follow(followerId, mine, target));
        assertTrue(service.unfollow(followerId, mine, target));
        verify(follows).delete(followerId, followingId);
    }

    @Test
    void anotherMembersHandleIsForbiddenAndUnknownTargetIsNotFoundWithoutWrites() {
        existingProfiles();
        UUID otherId = UUID.randomUUID();
        Handle other = handleOf(otherId);
        Handle unknown = new Handle("nobody1");
        when(profiles.findByHandle(unknown)).thenReturn(Optional.empty());
        assertEquals(FollowException.Reason.FORBIDDEN, assertThrows(FollowException.class,
                () -> service.follow(followerId, handleOf(followingId), other)).reason());
        assertEquals(FollowException.Reason.FORBIDDEN, assertThrows(FollowException.class,
                () -> service.unfollow(followerId, handleOf(followingId), other)).reason());
        assertEquals(FollowException.Reason.MEMBER_NOT_FOUND, assertThrows(FollowException.class,
                () -> service.follow(followerId, handleOf(followerId), unknown)).reason());
        assertEquals(FollowException.Reason.MEMBER_NOT_FOUND, assertThrows(FollowException.class,
                () -> service.unfollow(followerId, unknown, handleOf(followingId))).reason());
        verifyNoInteractions(follows, outbox);
    }

    @Test
    void repeatedFollowSucceedsWithoutCreatingAnotherRelationship() {
        existingProfiles();
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true, false);
        when(follows.confirm(eq(followerId), eq(followingId), any())).thenReturn(true);
        assertTrue(service.follow(followerId, followingId));
        assertFalse(service.follow(followerId, followingId));
        verify(follows, times(1)).confirm(eq(followerId), eq(followingId), any());
        verify(outbox, times(1)).append(any());
    }

    @Test
    void unconfirmedFollowRecordsNoEvent() {
        existingProfiles();
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true);
        when(follows.confirm(eq(followerId), eq(followingId), any())).thenReturn(false);
        assertThrows(FollowException.class, () -> service.follow(followerId, followingId));
        verify(outbox, never()).append(any());
    }

    @Test
    void unfollowRecordsEventOnlyWhenConfirmedRelationshipWasRemoved() {
        when(follows.delete(followerId, followingId)).thenReturn(true, false);
        service.unfollow(followerId, followingId);
        service.unfollow(followerId, followingId);
        assertFollowEvent("member.follow.unfollowed");
    }

    @Test
    void refollowAfterUnfollowRecordsEventWithNewEventId() {
        existingProfiles();
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true);
        when(follows.confirm(eq(followerId), eq(followingId), any())).thenReturn(true);
        when(follows.delete(followerId, followingId)).thenReturn(true);
        service.follow(followerId, followingId);
        service.unfollow(followerId, followingId);
        service.follow(followerId, followingId);
        ArgumentCaptor<OutboxEvent> events = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox, times(3)).append(events.capture());
        var followed = events.getAllValues().stream()
                .filter(event -> event.eventType().equals("member.follow.followed")).toList();
        assertEquals(2, followed.size());
        assertNotEquals(followed.get(0).eventId(), followed.get(1).eventId());
    }

    private void assertFollowEvent(String eventType) {
        ArgumentCaptor<OutboxEvent> event = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).append(event.capture());
        assertEquals(eventType, event.getValue().eventType());
        assertEquals(followerId, event.getValue().aggregateUuid());
        assertEquals(Map.of("followerUuid", followerId.toString(), "followingUuid", followingId.toString()),
                event.getValue().payload());
        assertEquals(NOW, event.getValue().occurredAt());
    }

    @Test
    void removesRelationshipCreatedWhileTargetWasWithdrawing() {
        Profile follower = new Profile(followerId, followerId.toString(), "Follower", null, null);
        when(profiles.find(followerId)).thenReturn(Optional.of(follower));
        when(profiles.find(followingId))
                .thenReturn(Optional.of(new Profile(followingId, followingId.toString(), "Target", null, null)), Optional.empty());
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true);
        var exception = assertThrows(FollowException.class, () -> service.follow(followerId, followingId));
        assertEquals(FollowException.Reason.MEMBER_NOT_FOUND, exception.reason());
        verify(follows).deletePending(eq(followerId), eq(followingId), any());
        verify(follows, never()).confirm(eq(followerId), eq(followingId), any());
    }

    @Test
    void removesNewRelationshipWhenRecheckLookupFails() {
        ProfileException outage = new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE);
        when(profiles.find(followerId)).thenReturn(Optional.of(new Profile(followerId, followerId.toString(), "Follower", null, null)));
        when(profiles.find(followingId))
                .thenReturn(Optional.of(new Profile(followingId, followingId.toString(), "Target", null, null)))
                .thenThrow(outage);
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true);
        assertSame(outage, assertThrows(ProfileException.class, () -> service.follow(followerId, followingId)));
        verify(follows).deletePending(eq(followerId), eq(followingId), any());
        verify(follows, never()).confirm(eq(followerId), eq(followingId), any());
    }

    @Test
    void keepsRecheckFailureWhenCleanupAlsoFails() {
        ProfileException outage = new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE);
        FollowException cleanupFailure = new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE);
        when(profiles.find(followerId)).thenReturn(Optional.of(new Profile(followerId, followerId.toString(), "Follower", null, null)));
        when(profiles.find(followingId))
                .thenReturn(Optional.of(new Profile(followingId, followingId.toString(), "Target", null, null)))
                .thenThrow(outage);
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true);
        doThrow(cleanupFailure).when(follows).deletePending(eq(followerId), eq(followingId), any());
        var thrown = assertThrows(ProfileException.class, () -> service.follow(followerId, followingId));
        assertSame(outage, thrown);
        assertSame(cleanupFailure, thrown.getSuppressed()[0]);
        // The pair is never confirmed, so it stays invisible until the TTL index removes it.
        verify(follows, never()).confirm(eq(followerId), eq(followingId), any());
    }

    @Test
    void confirmsAndCleansOnlyThePendingGenerationItCreated() {
        existingProfiles();
        var tokens = ArgumentCaptor.forClass(UUID.class);
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), tokens.capture())).thenReturn(true);
        when(follows.confirm(eq(followerId), eq(followingId), any())).thenReturn(true);
        service.follow(followerId, followingId);
        service.follow(followerId, followingId);
        verify(follows).confirm(followerId, followingId, tokens.getAllValues().get(0));
        verify(follows).confirm(followerId, followingId, tokens.getAllValues().get(1));
        assertNotEquals(tokens.getAllValues().get(0), tokens.getAllValues().get(1));
    }

    @Test
    void reportsFailureWhenWithdrawalRemovedPairBeforeConfirmation() {
        existingProfiles();
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenReturn(true);
        when(follows.confirm(eq(followerId), eq(followingId), any())).thenReturn(false);
        var exception = assertThrows(FollowException.class, () -> service.follow(followerId, followingId));
        assertEquals(FollowException.Reason.SERVICE_UNAVAILABLE, exception.reason());
    }

    @Test
    void rejectsSelfFollowBeforeAccessingStorage() {
        var exception = assertThrows(FollowException.class, () -> service.follow(followerId, followerId));
        assertEquals(FollowException.Reason.SELF_FOLLOW, exception.reason());
        verifyNoInteractions(profiles, follows);
    }

    @Test
    void rejectsMissingFollowerWithoutChangingRelationships() {
        when(profiles.find(followerId)).thenReturn(Optional.empty());
        var exception = assertThrows(FollowException.class, () -> service.follow(followerId, followingId));
        assertEquals(FollowException.Reason.MEMBER_NOT_FOUND, exception.reason());
        verify(profiles, never()).find(followingId);
        verifyNoInteractions(follows);
    }

    @Test
    void rejectsMissingFollowingMemberWithoutChangingRelationships() {
        when(profiles.find(followerId)).thenReturn(Optional.of(profile(followerId)));
        when(profiles.find(followingId)).thenReturn(Optional.empty());
        var exception = assertThrows(FollowException.class, () -> service.follow(followerId, followingId));
        assertEquals(FollowException.Reason.MEMBER_NOT_FOUND, exception.reason());
        verifyNoInteractions(follows);
    }

    @Test
    void unfollowAndRetryDoNotRequireProfilesOrModifyOtherRelationships() {
        when(follows.delete(followerId, followingId)).thenReturn(true, false);
        assertTrue(service.unfollow(followerId, followingId));
        assertFalse(service.unfollow(followerId, followingId));
        verifyNoInteractions(profiles);
    }

    @Test
    void rejectsMissingIdentifiersBeforeStorageAccess() {
        assertThrows(NullPointerException.class, () -> service.follow(null, followingId));
        assertThrows(NullPointerException.class, () -> service.follow(followerId, null));
        assertThrows(NullPointerException.class, () -> service.unfollow(null, followingId));
        assertThrows(NullPointerException.class, () -> service.unfollow(followerId, null));
        verifyNoInteractions(profiles, follows);
    }

    @Test
    void propagatesStorageFailure() {
        existingProfiles();
        var failure = new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE);
        when(follows.createPending(eq(new Follow(followerId, followingId, NOW)), any())).thenThrow(failure);
        assertSame(failure, assertThrows(FollowException.class, () -> service.follow(followerId, followingId)));
    }

    private void existingProfiles() {
        when(profiles.find(followerId)).thenReturn(Optional.of(profile(followerId)));
        when(profiles.find(followingId)).thenReturn(Optional.of(profile(followingId)));
        when(profiles.findByHandle(handleOf(followerId))).thenReturn(Optional.of(profile(followerId)));
        when(profiles.findByHandle(handleOf(followingId))).thenReturn(Optional.of(profile(followingId)));
    }

    private static Handle handleOf(UUID accountId) {
        return new Handle(accountId.toString());
    }

    private static Profile profile(UUID accountId) {
        return new Profile(accountId, accountId.toString(), "Member", null, null);
    }
}
