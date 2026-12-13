package com.kjh.member.profile.application.port.out;

import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.MemberStatus;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProfileStorePort {

    // Returns false if this UUID already exists or was withdrawn, preserving every stored field.
    boolean createIfAbsent(UUID accountId, Handle handle, Nickname nickname);

    // Withdrawn profiles are treated as absent by find, findAll and update.
    Optional<Profile> find(UUID accountId);

    // Empty only when neither a profile nor a withdrawal tombstone exists.
    // Matches the handle case-insensitively and skips withdrawn members.
    Optional<Profile> findByHandle(Handle handle);

    Optional<MemberStatus> findStatus(UUID accountId);

    // Loads existing profiles in one query; missing UUIDs are omitted, order is unspecified.
    List<Profile> findAll(Collection<UUID> accountIds);

    // profileMedia is the linked media for changes.profileMediaId(), applied only when profileMediaPresent is set.
    Optional<Profile> update(UUID accountId, ProfileChanges changes, ProfileMedia profileMedia);

    boolean nicknameExists(Nickname nickname);

    // Idempotently keeps a tombstone without personal fields, even when no profile existed.
    // Returns true only for the first withdrawal; call it inside a transaction so concurrent calls cannot both see it.
    boolean withdraw(UUID accountId, Instant withdrawnAt);
}
