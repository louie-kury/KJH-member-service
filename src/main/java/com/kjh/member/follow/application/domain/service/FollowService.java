package com.kjh.member.follow.application.domain.service;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.follow.application.domain.model.Follow;
import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.follow.application.port.in.ManageFollowUseCase;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public final class FollowService implements ManageFollowUseCase {

    private final FollowStorePort follows;
    private final ProfileStorePort profiles;
    private final OutboxStorePort outbox;
    private final StoreTransactions transactions;
    private final Clock clock;

    @Autowired
    public FollowService(FollowStorePort follows, ProfileStorePort profiles, OutboxStorePort outbox,
            StoreTransactions transactions) {
        this(follows, profiles, outbox, transactions, Clock.systemUTC());
    }

    FollowService(FollowStorePort follows, ProfileStorePort profiles, OutboxStorePort outbox,
            StoreTransactions transactions, Clock clock) {
        this.follows = follows;
        this.profiles = profiles;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public boolean follow(UUID followerId, Handle handle, Handle targetHandle) {
        return follow(followerId, targetOf(followerId, handle, targetHandle));
    }

    public boolean follow(UUID followerId, UUID followingId) {
        Follow follow = new Follow(followerId, followingId, clock.instant());
        requireMembers(followerId, followingId);
        // Each request confirms or removes only the pending generation it rechecked.
        UUID token = UUID.randomUUID();
        if (!follows.createPending(follow, token)) {
            return false;
        }
        try {
            // A withdrawal may have cleaned relationships between the check and the insert.
            requireMembers(followerId, followingId);
        } catch (RuntimeException exception) {
            // If this cleanup also fails, the pending pair stays invisible until the TTL index removes it.
            try {
                follows.deletePending(followerId, followingId, token);
            } catch (RuntimeException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
        // Only confirmation joins the transaction: the pending pair must commit at once so a withdrawal sweep sees it.
        transactions.run(() -> {
            if (!follows.confirm(followerId, followingId, token)) {
                // A withdrawal removed this generation or another request took it over; the client retry sees the final state.
                throw new FollowException(FollowException.Reason.SERVICE_UNAVAILABLE);
            }
            outbox.append(followEvent("member.follow.followed", followerId, followingId));
        });
        return true;
    }

    private OutboxEvent followEvent(String eventType, UUID followerId, UUID followingId) {
        return OutboxEvent.create(eventType, followerId,
                Map.of("followerUuid", followerId.toString(), "followingUuid", followingId.toString()),
                clock.instant());
    }

    // The path handle must name the caller, so nobody changes another member's relationships.
    private UUID targetOf(UUID followerId, Handle handle, Handle targetHandle) {
        if (!memberId(handle).equals(followerId)) {
            throw new FollowException(FollowException.Reason.FORBIDDEN);
        }
        return memberId(targetHandle);
    }

    private UUID memberId(Handle handle) {
        Objects.requireNonNull(handle, "handle");
        return profiles.findByHandle(handle).map(Profile::accountId)
                .orElseThrow(() -> new FollowException(FollowException.Reason.MEMBER_NOT_FOUND));
    }

    private void requireMembers(UUID followerId, UUID followingId) {
        if (profiles.find(followerId).isEmpty() || profiles.find(followingId).isEmpty()) {
            throw new FollowException(FollowException.Reason.MEMBER_NOT_FOUND);
        }
    }

    @Override
    public boolean unfollow(UUID followerId, Handle handle, Handle targetHandle) {
        return unfollow(followerId, targetOf(followerId, handle, targetHandle));
    }

    public boolean unfollow(UUID followerId, UUID followingId) {
        Objects.requireNonNull(followerId, "followerId");
        Objects.requireNonNull(followingId, "followingId");
        return transactions.execute(() -> {
            boolean deleted = follows.delete(followerId, followingId);
            if (deleted) {
                outbox.append(followEvent("member.follow.unfollowed", followerId, followingId));
            }
            return deleted;
        });
    }
}
