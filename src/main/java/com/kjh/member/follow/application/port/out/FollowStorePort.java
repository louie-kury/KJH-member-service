package com.kjh.member.follow.application.port.out;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowSlice;
import java.util.UUID;

public interface FollowStorePort {

    // Stores the pair as invisible pending, or refreshes an existing pending one; Mongo TTL removes it unless confirmed.
    // Returns false when the pair is already confirmed, preserving its original creation time.
    boolean createPending(Follow follow);

    // Makes the pair visible. Returns false when the pair no longer exists, e.g. a withdrawal removed it.
    boolean confirm(UUID followerId, UUID followingId);

    // Removes the pair only while it is pending. Confirmed relationships are preserved.
    void deletePending(UUID followerId, UUID followingId);

    // Returns false when the pair is already absent. Other relationships are preserved.
    boolean delete(UUID followerId, UUID followingId);

    // Reads descending createdAt/id order, with an opaque cursor for the next page.
    FollowSlice find(UUID accountId, FollowDirection direction, int limit, String cursor);

    long count(UUID accountId, FollowDirection direction);

    // Removes every relationship in either direction for the account; idempotent.
    void deleteAll(UUID accountId);
}
