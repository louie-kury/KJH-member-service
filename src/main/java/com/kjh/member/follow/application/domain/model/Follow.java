package com.kjh.member.follow.application.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Follow(UUID followerId, UUID followingId, Instant createdAt) {

    public Follow {
        Objects.requireNonNull(followerId, "followerId");
        Objects.requireNonNull(followingId, "followingId");
        Objects.requireNonNull(createdAt, "createdAt");
        if (followerId.equals(followingId)) {
            throw new FollowException(FollowException.Reason.SELF_FOLLOW);
        }
    }
}
