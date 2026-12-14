package com.kjh.member.profile.application.port.in;

import com.kjh.member.profile.application.domain.model.Handle;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import java.util.UUID;

public interface ManageProfileUseCase {

    boolean create(UUID accountId, Handle handle, Nickname nickname);

    Profile get(UUID accountId);

    Profile get(Handle handle);

    // The caller's accountId comes from the verified internal JWT subject.
    Profile update(UUID accountId, ProfileChanges changes);
}
