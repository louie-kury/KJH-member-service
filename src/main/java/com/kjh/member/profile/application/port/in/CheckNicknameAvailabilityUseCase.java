package com.kjh.member.profile.application.port.in;

import com.kjh.member.profile.application.domain.model.Nickname;

public interface CheckNicknameAvailabilityUseCase {

    boolean isAvailable(Nickname nickname);
}
