package com.kjh.member.profile.application.domain.service;

import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileException;
import com.kjh.member.profile.application.port.in.CheckNicknameAvailabilityUseCase;
import com.kjh.member.profile.application.port.in.ManageProfileUseCase;
import com.kjh.member.profile.application.port.out.ProfileStorePort;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public final class ProfileService implements ManageProfileUseCase, CheckNicknameAvailabilityUseCase {

    private final ProfileStorePort profiles;

    public ProfileService(ProfileStorePort profiles) {
        this.profiles = profiles;
    }

    @Override
    public boolean create(UUID accountId, Nickname nickname) {
        return profiles.createIfAbsent(accountId, nickname);
    }

    @Override
    public Profile get(UUID accountId) {
        return profiles.find(accountId)
                .orElseThrow(() -> new ProfileException(ProfileException.Reason.PROFILE_NOT_FOUND));
    }

    @Override
    public Profile update(UUID accountId, ProfileChanges changes) {
        return profiles.update(accountId, changes)
                .orElseThrow(() -> new ProfileException(ProfileException.Reason.PROFILE_NOT_FOUND));
    }

    @Override
    public boolean isAvailable(Nickname nickname) {
        return !profiles.nicknameExists(nickname);
    }
}
