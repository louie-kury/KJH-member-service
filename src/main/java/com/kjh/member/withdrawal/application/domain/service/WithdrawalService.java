package com.kjh.member.withdrawal.application.domain.service;

import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import com.kjh.member.withdrawal.application.port.in.WithdrawMemberUseCase;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public final class WithdrawalService implements WithdrawMemberUseCase {

    private final ProfileStorePort profiles;
    private final FollowStorePort follows;
    private final Clock clock;

    @Autowired
    public WithdrawalService(ProfileStorePort profiles, FollowStorePort follows) {
        this(profiles, follows, Clock.systemUTC());
    }

    WithdrawalService(ProfileStorePort profiles, FollowStorePort follows, Clock clock) {
        this.profiles = profiles;
        this.follows = follows;
        this.clock = clock;
    }

    @Override
    public void withdraw(UUID accountId) {
        Objects.requireNonNull(accountId, "accountId");
        // The tombstone comes first so new follows fail before the relationship sweep; retries repeat both steps.
        profiles.withdraw(accountId, clock.instant());
        follows.deleteAll(accountId);
    }
}
