package com.kjh.member.profile.application.port.out;

import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProfileStorePort {

    // Returns false if this UUID already exists, preserving every stored field.
    boolean createIfAbsent(UUID accountId, Nickname nickname);

    Optional<Profile> find(UUID accountId);

    // Loads existing profiles in one query; missing UUIDs are omitted, order is unspecified.
    List<Profile> findAll(Collection<UUID> accountIds);

    Optional<Profile> update(UUID accountId, ProfileChanges changes);

    boolean nicknameExists(Nickname nickname);
}
