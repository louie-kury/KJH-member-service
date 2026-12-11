package com.kjh.member.follow.application.port.out;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowSlice;
import java.util.UUID;

public interface FollowStorePort {

    // Stores the pair as invisible pending owned by the token, or takes over an existing pending one;
    // Mongo TTL removes it unless confirmed. Returns false when the pair is already confirmed, preserving it.
    boolean createPending(Follow follow, UUID token);

    // Makes the pair visible only while it is still pending under the same token; returns whether it did.
    boolean confirm(UUID followerId, UUID followingId, UUID token);

    // Removes the pair only while it is still pending under the same token. Confirmed relationships are preserved.
    void deletePending(UUID followerId, UUID followingId, UUID token);

    // Removes the pair, pending or confirmed; returns true only when a confirmed relationship was removed.
    // Other relationships are preserved.
    boolean delete(UUID followerId, UUID followingId);

    // Reads descending createdAt/id order, with an opaque cursor for the next page.
    FollowSlice find(UUID accountId, FollowDirection direction, int limit, String cursor);

    long count(UUID accountId, FollowDirection direction);

    // Removes every relationship in either direction for the account; idempotent.
    void deleteAll(UUID accountId);
}
