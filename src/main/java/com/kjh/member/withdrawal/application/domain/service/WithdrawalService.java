package com.kjh.member.withdrawal.application.domain.service;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.follow.application.port.out.FollowStorePort;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import com.kjh.member.withdrawal.application.port.in.WithdrawMemberUseCase;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public final class WithdrawalService implements WithdrawMemberUseCase {

    private final ProfileStorePort profiles;
    private final FollowStorePort follows;
    private final OutboxStorePort outbox;
    private final StoreTransactions transactions;
    private final Clock clock;

    @Autowired
    public WithdrawalService(ProfileStorePort profiles, FollowStorePort follows, OutboxStorePort outbox,
            StoreTransactions transactions) {
        this(profiles, follows, outbox, transactions, Clock.systemUTC());
    }

    WithdrawalService(ProfileStorePort profiles, FollowStorePort follows, OutboxStorePort outbox,
            StoreTransactions transactions, Clock clock) {
        this.profiles = profiles;
        this.follows = follows;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public void withdraw(UUID accountId) {
        Objects.requireNonNull(accountId, "accountId");
        // The tombstone comes first so new follows fail before the relationship sweep; retries repeat both steps.
        transactions.run(() -> {
            Instant now = clock.instant();
            if (profiles.withdraw(accountId, now)) {
                outbox.append(OutboxEvent.create("member.profile.withdrawn", accountId, Map.of(), now));
            }
        });
        // The sweep stays outside the transaction: it is idempotent and withdrawn already tells consumers to clean up.
        follows.deleteAll(accountId);
    }
}
