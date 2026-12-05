package com.kjh.member.profile.application.port.out;

import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import java.util.Optional;
import java.util.UUID;

public interface ProfileStorePort {

    // Returns false if this UUID already exists, preserving every stored field.
    boolean createIfAbsent(UUID accountId, Nickname nickname);

    Optional<Profile> find(UUID accountId);

    Optional<Profile> update(UUID accountId, ProfileChanges changes);

    boolean nicknameExists(Nickname nickname);
}
