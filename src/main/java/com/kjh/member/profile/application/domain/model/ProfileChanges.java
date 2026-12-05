package com.kjh.member.profile.application.domain.model;

public record ProfileChanges(
        Nickname nickname,
        boolean statusMessagePresent,
        String statusMessage,
        boolean profileImageUrlPresent) {

    public ProfileChanges {
        if (nickname == null && !statusMessagePresent && !profileImageUrlPresent) {
            throw new ProfileException(ProfileException.Reason.EMPTY_PATCH);
        }
        if (statusMessage != null && statusMessage.codePointCount(0, statusMessage.length()) > 100) {
            throw new IllegalArgumentException("상태 메시지는 100자 이내로 입력해 주세요.");
        }
    }
}
