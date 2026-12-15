package com.kjh.member.profile.application.domain.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
    void updatesVerifiedAccountWithoutLookingUpAHandle() {
        Profile own = new Profile(accountId, null, "철수", "안녕", null);
        when(profiles.find(accountId)).thenReturn(Optional.of(own));
        when(profiles.update(accountId, changes, null)).thenReturn(
                Optional.of(new Profile(accountId, null, "철수", "반가워", null)));
        assertEquals("반가워", service.update(accountId, changes).statusMessage());
        verify(profiles, never()).findByHandle(any());
        verify(profiles).update(accountId, changes, null);
    }

    @Test
    void missingOwnProfileDoesNotWriteOrPublish() {
        when(profiles.find(accountId)).thenReturn(Optional.empty());
        assertEquals(ProfileException.Reason.PROFILE_NOT_FOUND,
                assertThrows(ProfileException.class, () -> service.update(accountId, changes)).reason());
        verify(profiles, never()).update(any(), any(), any());
        verifyNoInteractions(media, outbox);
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
        ProfileMedia photo = new ProfileMedia(mediaId, UUID.randomUUID(), "a.jpg", "image/jpeg", 10,
                "/media/" + mediaId);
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

    @Test
    void replacingPhotoReleasesOnlyPreviousAttachment() {
        ProfileMedia previous = photo(UUID.randomUUID(), UUID.randomUUID());
        ProfileMedia next = photo(UUID.randomUUID(), UUID.randomUUID());
        ProfileChanges replace = new ProfileChanges(null, false, null, true, next.mediaId());
        when(media.link(accountId, next.mediaId())).thenReturn(next);
        when(profiles.find(accountId)).thenReturn(Optional.of(withPhoto(previous)));
        when(profiles.update(accountId, replace, next)).thenReturn(Optional.of(withPhoto(next)));

        service.update(accountId, replace);

        assertRelease(previous.attachmentId());
        verify(media, never()).attachmentId(any(), any());
    }

    @Test
    void removingPhotoReleasesStoredAttachmentWithoutCallingMedia() {
        ProfileMedia previous = photo(UUID.randomUUID(), UUID.randomUUID());
        ProfileChanges remove = new ProfileChanges(null, false, null, true, null);
        when(profiles.find(accountId)).thenReturn(Optional.of(withPhoto(previous)));
        when(profiles.update(accountId, remove, null)).thenReturn(Optional.of(withPhoto(null)));

        service.update(accountId, remove);

        assertRelease(previous.attachmentId());
        verifyNoInteractions(media);
    }

    @Test
    void legacyPhotoIsLookedUpBeforeItIsRemoved() {
        ProfileMedia previous = photo(UUID.randomUUID(), null);
        UUID attachmentId = UUID.randomUUID();
        ProfileChanges remove = new ProfileChanges(null, false, null, true, null);
        when(profiles.find(accountId)).thenReturn(Optional.of(withPhoto(previous)));
        when(media.attachmentId(accountId, previous.mediaId())).thenReturn(attachmentId);
        when(profiles.update(accountId, remove, null)).thenReturn(Optional.of(withPhoto(null)));

        service.update(accountId, remove);

        var order = inOrder(media, profiles);
        order.verify(media).attachmentId(accountId, previous.mediaId());
        order.verify(profiles).update(accountId, remove, null);
        assertRelease(attachmentId);
    }

    @Test
    void failedLegacyLookupPreservesPhotoAndCreatesNoEvents() {
        ProfileMedia previous = photo(UUID.randomUUID(), null);
        when(profiles.find(accountId)).thenReturn(Optional.of(withPhoto(previous)));
        when(media.attachmentId(accountId, previous.mediaId()))
                .thenThrow(new ProfileException(ProfileException.Reason.SERVICE_UNAVAILABLE));

        assertThrows(ProfileException.class,
                () -> service.update(accountId, new ProfileChanges(null, false, null, true, null)));

        verify(profiles, never()).update(any(), any(), any());
        verifyNoInteractions(outbox);
    }

    @Test
    void keepingSameMediaDoesNotReleaseOrLookUpLegacyAttachment() {
        UUID mediaId = UUID.randomUUID();
        ProfileMedia previous = photo(mediaId, null);
        ProfileMedia next = photo(mediaId, UUID.randomUUID());
        ProfileChanges same = new ProfileChanges(null, false, null, true, mediaId);
        when(media.link(accountId, mediaId)).thenReturn(next);
        when(profiles.find(accountId)).thenReturn(Optional.of(withPhoto(previous)));
        when(profiles.update(accountId, same, next)).thenReturn(Optional.of(withPhoto(next)));

        service.update(accountId, same);

        ArgumentCaptor<OutboxEvent> event = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).append(event.capture());
        assertEquals("member.profile.updated", event.getValue().eventType());
        verify(media, never()).attachmentId(any(), any());
    }

    @Test
    void failedPhotoSaveCreatesNoRelease() {
        ProfileMedia previous = photo(UUID.randomUUID(), UUID.randomUUID());
        ProfileChanges remove = new ProfileChanges(null, false, null, true, null);
        when(profiles.find(accountId)).thenReturn(Optional.of(withPhoto(previous)));
        when(profiles.update(accountId, remove, null)).thenThrow(new IllegalStateException("save failed"));

        assertThrows(IllegalStateException.class, () -> service.update(accountId, remove));

        verifyNoInteractions(outbox);
    }

    @Test
    void statusOnlyUpdateDoesNotReleaseExistingPhoto() {
        ProfileMedia previous = photo(UUID.randomUUID(), null);
        when(profiles.find(accountId)).thenReturn(Optional.of(withPhoto(previous)));
        when(profiles.update(accountId, changes, null))
                .thenReturn(Optional.of(new Profile(accountId, null, "철수", "반가워", previous)));

        service.update(accountId, changes);

        verifyNoInteractions(media);
        ArgumentCaptor<OutboxEvent> event = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).append(event.capture());
        assertEquals("member.profile.updated", event.getValue().eventType());
    }

    private Profile withPhoto(ProfileMedia photo) {
        return new Profile(accountId, null, "철수", null, photo);
    }

    private static ProfileMedia photo(UUID mediaId, UUID attachmentId) {
        return new ProfileMedia(mediaId, attachmentId, "a.jpg", "image/jpeg", 10, "/media/" + mediaId);
    }

    private void assertRelease(UUID attachmentId) {
        ArgumentCaptor<OutboxEvent> events = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox, times(2)).append(events.capture());
        OutboxEvent release = events.getAllValues().get(1);
        assertEquals("member.photo.released", release.eventType());
        assertEquals("member.photo.v1", release.topic());
        assertEquals(accountId, release.aggregateUuid());
        assertEquals(Map.of("attachmentId", attachmentId.toString(), "releasedAt", NOW.toString()), release.payload());
        assertEquals(NOW, release.occurredAt());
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
