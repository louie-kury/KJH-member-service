package com.kjh.member.follow.application.domain.service;

import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.in.ManageFollowUseCase;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public final class FollowService implements ManageFollowUseCase {

    private final FollowStorePort follows;
    private final ProfileStorePort profiles;
    private final Clock clock;

    @Autowired
    public FollowService(FollowStorePort follows, ProfileStorePort profiles) {
        this(follows, profiles, Clock.systemUTC());
    }

    FollowService(FollowStorePort follows, ProfileStorePort profiles, Clock clock) {
        this.follows = follows;
        this.profiles = profiles;
        this.clock = clock;
    }

    @Override
    public boolean follow(UUID followerId, UUID followingId) {
        Follow follow = new Follow(followerId, followingId, clock.instant());
        requireMembers(followerId, followingId);
        if (!follows.createPending(follow)) {
            return false;
        }
        try {
            // A withdrawal may have cleaned relationships between the check and the insert.
            requireMembers(followerId, followingId);
        } catch (RuntimeException exception) {
            // If this cleanup also fails, the pending pair stays invisible until the TTL index removes it.
            try {
                follows.deletePending(followerId, followingId);
            } catch (RuntimeException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
        if (!follows.confirm(followerId, followingId)) {
            // A withdrawal removed the pair after the recheck; the client retry will observe the missing member.
            throw new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE);
        }
        return true;
    }

    private void requireMembers(UUID followerId, UUID followingId) {
        if (profiles.find(followerId).isEmpty() || profiles.find(followingId).isEmpty()) {
            throw new FollowException(FollowException.Reason.MEMBER_NOT_FOUND);
        }
    }

    @Override
    public boolean unfollow(UUID followerId, UUID followingId) {
        Objects.requireNonNull(followerId, "followerId");
        Objects.requireNonNull(followingId, "followingId");
        return follows.delete(followerId, followingId);
    }
}
