package com.kjh.member.profile.application.domain.service;

import com.kjh.member.common.StoreTransactions;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.port.in.CheckNicknameAvailabilityUseCase;
import com.kjh.member.profile.application.port.in.ManageProfileUseCase;
import com.kjh.member.profile.application.port.in.ReadMemberStatusUseCase;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public final class ProfileService
        implements ManageProfileUseCase, CheckNicknameAvailabilityUseCase, ReadMemberStatusUseCase {

    private final ProfileStorePort profiles;
    private final OutboxStorePort outbox;
    private final StoreTransactions transactions;
    private final Clock clock;

    @Autowired
    public ProfileService(ProfileStorePort profiles, OutboxStorePort outbox, StoreTransactions transactions) {
        this(profiles, outbox, transactions, Clock.systemUTC());
    }

    ProfileService(ProfileStorePort profiles, OutboxStorePort outbox, StoreTransactions transactions, Clock clock) {
        this.profiles = profiles;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public boolean create(UUID accountId, Nickname nickname) {
        return transactions.execute(() -> {
            boolean created = profiles.createIfAbsent(accountId, nickname);
            if (created) {
                outbox.append(snapshotEvent("member.profile.created",
                        new Profile(accountId, nickname.value(), null, null)));
            }
            return created;
        });
    }

    @Override
    public Profile get(UUID accountId) {
        return profiles.find(accountId).orElseThrow(ProfileService::notFound);
    }

    @Override
    public MemberStatus status(UUID accountId) {
        return profiles.findStatus(accountId)
                .orElseThrow(() -> new ProfileException(ProfileException.Reason.MEMBER_NOT_FOUND));
    }

    @Override
    public Profile update(UUID accountId, ProfileChanges changes) {
        return transactions.execute(() -> {
            // Reading inside the transaction makes the comparison see exactly the state this update replaces.
            Profile before = profiles.find(accountId).orElseThrow(ProfileService::notFound);
            Profile after = profiles.update(accountId, changes).orElseThrow(ProfileService::notFound);
            if (!after.equals(before)) {
                outbox.append(snapshotEvent("member.profile.updated", after));
            }
            return after;
        });
    }

    @Override
    public boolean isAvailable(Nickname nickname) {
        return !profiles.nicknameExists(nickname);
    }

    private OutboxEvent snapshotEvent(String eventType, Profile profile) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("nickname", profile.nickname());
        payload.put("statusMessage", profile.statusMessage());
        payload.put("profileImageUrl", profile.profileImageUrl());
        return OutboxEvent.create(eventType, profile.accountId(), payload, clock.instant());
    }

    private static ProfileException notFound() {
        return new ProfileException(ProfileException.Reason.PROFILE_NOT_FOUND);
    }
}
