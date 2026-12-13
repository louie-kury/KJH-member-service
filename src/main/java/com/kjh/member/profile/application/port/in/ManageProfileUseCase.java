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

    // Updates only when the handle names the caller;
    // another member's handle is FORBIDDEN, an unknown one MEMBER_NOT_FOUND.
    Profile update(UUID accountId, Handle handle, ProfileChanges changes);
}
