package com.kjh.member.profile.application.domain.model;

import java.util.UUID;

public record ProfileChanges(
        Nickname nickname,
        boolean statusMessagePresent,
        String statusMessage,
        boolean profileMediaPresent,
        UUID profileMediaId) {

    public ProfileChanges {
        if (nickname == null && !statusMessagePresent && !profileMediaPresent) {
            throw new ProfileException(ProfileException.Reason.EMPTY_PATCH);
        }
        if (statusMessage != null && statusMessage.codePointCount(0, statusMessage.length()) > 100) {
            throw new IllegalArgumentException("상태 메시지는 100자 이내로 입력해 주세요.");
        }
        if (!profileMediaPresent && profileMediaId != null) {
            throw new IllegalArgumentException("profileMediaId requires profileMediaPresent");
        }
    }
}
