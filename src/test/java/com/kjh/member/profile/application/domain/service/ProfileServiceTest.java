package com.kjh.member.profile.application.domain.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.profile.application.port.out.ProfileMediaPort;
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
    private final ProfileMediaPort media = mock(ProfileMediaPort.class);
    private final OutboxStorePort outbox = mock(OutboxStorePort.class);
    private final ProfileService service = new ProfileService(profiles, media, outbox,
            new StoreTransactions(TransactionOperations.withoutTransaction()), Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID accountId = UUID.randomUUID();
    private final ProfileChanges changes = new ProfileChanges(null, true, "반가워", false, null);

    @Test
    void newProfileRecordsCreatedSnapshot() {
        Nickname nickname = new Nickname("철수");
        when(profiles.createIfAbsent(accountId, Handle.of(accountId, null), nickname)).thenReturn(true);
        service.create(accountId, Handle.of(accountId, null), nickname);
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
        when(profiles.createIfAbsent(accountId, Handle.of(accountId, null), nickname)).thenReturn(false);
        service.create(accountId, Handle.of(accountId, null), nickname);
        verify(outbox, never()).append(any());
    }

    @Test
    void updateByHandleRequiresCallersOwnHandleBeforeAnyWrite() {
        Handle mine = new Handle("caregiver01");
        Handle other = new Handle("someone01");
        Handle unknown = new Handle("nobody01");
        Profile own = new Profile(accountId, "caregiver01", "철수", "안녕", null);
        when(profiles.findByHandle(mine)).thenReturn(Optional.of(own));
        when(profiles.findByHandle(other)).thenReturn(
                Optional.of(new Profile(UUID.randomUUID(), "someone01", "영희", null, null)));
        when(profiles.findByHandle(unknown)).thenReturn(Optional.empty());
        ProfileChanges photo = new ProfileChanges(null, false, null, true, UUID.randomUUID());
        assertEquals(ProfileException.Reason.FORBIDDEN,
                assertThrows(ProfileException.class, () -> service.update(accountId, other, photo)).reason());
        assertEquals(ProfileException.Reason.MEMBER_NOT_FOUND,
                assertThrows(ProfileException.class, () -> service.update(accountId, unknown, photo)).reason());
        verifyNoInteractions(media, outbox);
        verify(profiles, never()).update(any(), any(), any());

        when(profiles.find(accountId)).thenReturn(Optional.of(own));
        when(profiles.update(accountId, changes, null)).thenReturn(
                Optional.of(new Profile(accountId, "caregiver01", "철수", "반가워", null)));
        assertEquals("반가워", service.update(accountId, mine, changes).statusMessage());
    }

    @Test
    void changedProfileRecordsUpdatedSnapshot() {
        when(profiles.find(accountId)).thenReturn(Optional.of(new Profile(accountId, accountId.toString(), "철수", "안녕", null)));
        when(profiles.update(accountId, changes, null))
                .thenReturn(Optional.of(new Profile(accountId, accountId.toString(), "철수", "반가워", null)));
        service.update(accountId, changes);
        assertEvent("member.profile.updated", snapshot("철수", "반가워"));
    }

    @Test
    void unchangedProfileRecordsNoEvent() {
        Profile same = new Profile(accountId, accountId.toString(), "철수", "안녕", null);
        when(profiles.find(accountId)).thenReturn(Optional.of(same));
        when(profiles.update(accountId, changes, null)).thenReturn(Optional.of(same));
        service.update(accountId, changes);
        verify(outbox, never()).append(any());
    }

    @Test
    void linkedPhotoIsStoredAfterMediaLinkAndPublishedById() {
        UUID mediaId = UUID.randomUUID();
        ProfileMedia photo = new ProfileMedia(mediaId, "a.jpg", "image/jpeg", 10, "/media/" + mediaId);
        ProfileChanges link = new ProfileChanges(null, false, null, true, mediaId);
        when(media.link(accountId, mediaId)).thenReturn(photo);
        when(profiles.find(accountId)).thenReturn(Optional.of(new Profile(accountId, accountId.toString(), "철수", null, null)));
        when(profiles.update(accountId, link, photo))
                .thenReturn(Optional.of(new Profile(accountId, accountId.toString(), "철수", null, photo)));
        service.update(accountId, link);
        var order = inOrder(media, profiles);
        order.verify(media).link(accountId, mediaId);
        order.verify(profiles).update(accountId, link, photo);
        Map<String, Object> payload = snapshot("철수", null);
        payload.put("profileMediaId", mediaId.toString());
        assertEvent("member.profile.updated", payload);
    }

    @Test
    void rejectedPhotoStoresNothing() {
        UUID mediaId = UUID.randomUUID();
        when(media.link(accountId, mediaId))
                .thenThrow(new ProfileException(ProfileException.Reason.INVALID_PROFILE_MEDIA));
        var error = assertThrows(ProfileException.class,
                () -> service.update(accountId, new ProfileChanges(null, false, null, true, mediaId)));
        assertEquals(ProfileException.Reason.INVALID_PROFILE_MEDIA, error.reason());
        verify(profiles, never()).update(any(), any(), any());
        verify(outbox, never()).append(any());
    }

    @Test
    void removingPhotoSkipsMediaService() {
        ProfileChanges remove = new ProfileChanges(null, false, null, true, null);
        Profile same = new Profile(accountId, accountId.toString(), "철수", null, null);
        when(profiles.find(accountId)).thenReturn(Optional.of(same));
        when(profiles.update(eq(accountId), eq(remove), eq(null))).thenReturn(Optional.of(same));
        service.update(accountId, remove);
        verify(media, never()).link(any(), any());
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
        payload.put("profileMediaId", null);
        return payload;
    }
}
