package com.kjh.member.follow.application.port.out;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowDirection;
import com.kjh.member.follow.application.domain.model.FollowSlice;
import java.util.UUID;

public interface FollowStorePort {

    // Returns false when the pair already exists, preserving its original creation time.
    boolean createIfAbsent(Follow follow);

    // Returns false when the pair is already absent. Other relationships are preserved.
    boolean delete(UUID followerId, UUID followingId);

    // Reads descending createdAt/id order, with an opaque cursor for the next page.
    FollowSlice find(UUID accountId, FollowDirection direction, int limit, String cursor);

    long count(UUID accountId, FollowDirection direction);

    // Removes every relationship in either direction for the account; idempotent.
    void deleteAll(UUID accountId);
}
