package com.kjh.member.withdrawal.application.port.in;

import java.util.UUID;

public interface WithdrawMemberUseCase {

    // Returns only after the profile tombstone and every follow relationship cleanup are committed.
    void withdraw(UUID accountId);
}
