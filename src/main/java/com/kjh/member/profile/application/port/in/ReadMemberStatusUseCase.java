package com.kjh.member.profile.application.port.in;

import com.kjh.member.profile.application.domain.model.MemberStatus;
import java.util.UUID;

public interface ReadMemberStatusUseCase {

    MemberStatus status(UUID accountId);
}
