package com.kjh.member.follow.application.domain.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.domain.model.FollowSlice;
import com.kjh.member.follow.application.port.in.FollowCountsResult;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReadFollowServiceTest {

    private final FollowStorePort follows = mock(FollowStorePort.class);
    private final ProfileStorePort profiles = mock(ProfileStorePort.class);
    private final ReadFollowService service = new ReadFollowService(follows, profiles);
    private final UUID owner = UUID.randomUUID();
    private final Handle ownerHandle = new Handle(owner.toString());
    private final UUID first = UUID.randomUUID();
    private final UUID second = UUID.randomUUID();

    @Test
    void readsBothDirectionsAndLoadsProfilesOnceWithoutChangingRelationshipOrder() {
        when(profiles.findByHandle(ownerHandle)).thenReturn(Optional.of(profile(owner)));
        when(profiles.findAll(List.of(first, second))).thenReturn(List.of(profile(second), profile(first)));
        for (FollowDirection direction : FollowDirection.values()) {
            List<Follow> relationships = direction == FollowDirection.FOLLOWERS
                    ? List.of(follow(first, owner), follow(second, owner))
                    : List.of(follow(owner, first), follow(owner, second));
            when(follows.find(owner, direction, 2, "previous")).thenReturn(new FollowSlice(relationships, "next"));
            var result = service.list(ownerHandle, direction, 2, "previous");
            assertEquals(List.of(first, second), result.items().stream().map(member -> member.accountId()).toList());
            assertEquals(first.toString(), result.items().get(0).handle());
            assertEquals("Member", result.items().get(0).nickname());
            assertEquals("https://example.com/avatar.png", result.items().get(0).profileImageUrl());
            assertEquals(Instant.EPOCH, result.items().get(0).createdAt());
            assertEquals("next", result.nextCursor());
        }
        verify(profiles, org.mockito.Mockito.times(2)).findByHandle(ownerHandle);
        verify(profiles, org.mockito.Mockito.times(2)).findAll(List.of(first, second));
        verifyNoMoreInteractions(profiles);
    }

    @Test
    void preservesRelationshipWhenRelatedProfileIsMissing() {
        when(profiles.findByHandle(ownerHandle)).thenReturn(Optional.of(profile(owner)));
        when(follows.find(owner, FollowDirection.FOLLOWING, 20, null))
                .thenReturn(new FollowSlice(List.of(follow(owner, first)), null));
        when(profiles.findAll(List.of(first))).thenReturn(List.of());
        var result = service.list(ownerHandle, FollowDirection.FOLLOWING, 20, null);
        assertEquals(first, result.items().get(0).accountId());
        assertNull(result.items().get(0).handle());
        assertNull(result.items().get(0).nickname());
        assertNull(result.items().get(0).profileImageUrl());
        assertNull(result.nextCursor());
    }

    @Test
    void countsBothDirectionsWithoutProfileBatchLookup() {
        when(profiles.findByHandle(ownerHandle)).thenReturn(Optional.of(profile(owner)));
        when(follows.count(owner, FollowDirection.FOLLOWERS)).thenReturn(7L);
        when(follows.count(owner, FollowDirection.FOLLOWING)).thenReturn(3L);
        assertEquals(new FollowCountsResult(7, 3), service.counts(ownerHandle));
        verify(profiles).findByHandle(ownerHandle);
        verifyNoMoreInteractions(profiles);
    }

    @Test
    void rejectsInvalidLimitsBeforeAnyStorageAccess() {
        for (int limit : new int[] {-1, 0, 101, Integer.MAX_VALUE}) {
            var exception = assertThrows(FollowException.class,
                    () -> service.list(ownerHandle, FollowDirection.FOLLOWING, limit, null));
            assertEquals(FollowException.Reason.INVALID_PAGE_SIZE, exception.reason());
        }
        verifyNoInteractions(profiles, follows);
    }

    @Test
    void rejectsMissingOwnerBeforeRelationshipReads() {
        when(profiles.findByHandle(ownerHandle)).thenReturn(Optional.empty());
        var exception = assertThrows(FollowException.class,
                () -> service.list(ownerHandle, FollowDirection.FOLLOWERS, 20, null));
        assertEquals(FollowException.Reason.MEMBER_NOT_FOUND, exception.reason());
        assertThrows(FollowException.class, () -> service.counts(ownerHandle));
        verifyNoInteractions(follows);
    }

    @Test
    void propagatesRelationshipReadFailure() {
        when(profiles.findByHandle(ownerHandle)).thenReturn(Optional.of(profile(owner)));
        var failure = new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE);
        when(follows.find(owner, FollowDirection.FOLLOWING, 20, null)).thenThrow(failure);
        assertSame(failure, assertThrows(FollowException.class,
                () -> service.list(ownerHandle, FollowDirection.FOLLOWING, 20, null)));
    }

    private static Profile profile(UUID id) {
        return new Profile(id, id.toString(), "Member", null,
                new ProfileMedia(UUID.randomUUID(), UUID.randomUUID(), "a.png", "image/png", 10,
                "https://example.com/avatar.png"));
    }

    private static Follow follow(UUID follower, UUID following) {
        return new Follow(follower, following, Instant.EPOCH);
    }
}
