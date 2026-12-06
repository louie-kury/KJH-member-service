package com.kjh.member.profile.adapter.in.web;

import com.kjh.member.common.adapter.in.web.ValidationException;
import com.kjh.member.profile.application.domain.model.Nickname;
import com.kjh.member.profile.application.domain.model.ProfileChanges;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ProfileWebMapper {

    private ProfileWebMapper() {}

    static UUID accountId(String value) {
        try {
            UUID uuid = UUID.fromString(value);
            if (!uuid.toString().equalsIgnoreCase(value)) {
                throw new IllegalArgumentException();
            }
            return uuid;
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("accountId", "올바른 계정 UUID를 입력해 주세요.");
        }
    }

    static Nickname nickname(Object value) {
        if (!(value instanceof String text)) {
            throw new ValidationException("nickname", "닉네임을 입력해 주세요.");
        }
        try {
            return new Nickname(text);
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("nickname", exception.getMessage());
        }
    }

    static Nickname initialNickname(Map<String, Object> body) {
        allowOnly(body, Set.of("nickname"));
        return nickname(body.get("nickname"));
    }

    static ProfileChanges changes(Map<String, Object> body) {
        allowOnly(body, Set.of("nickname", "statusMessage", "profileImageUrl"));
        Nickname nickname = body.containsKey("nickname") ? nickname(body.get("nickname")) : null;
        Object message = body.get("statusMessage");
        if (message != null && !(message instanceof String)) {
            throw new ValidationException("statusMessage", "상태 메시지는 문자열 또는 null로 입력해 주세요.");
        }
        if (message instanceof String text && text.codePointCount(0, text.length()) > 100) {
            throw new ValidationException("statusMessage", "상태 메시지는 100자 이내로 입력해 주세요.");
        }
        if (body.get("profileImageUrl") != null) {
            throw new ValidationException("profileImageUrl",
                    "프로필 이미지는 null로만 초기화할 수 있습니다. 이미지 URL 설정은 지원하지 않습니다.");
        }
        return new ProfileChanges(nickname, body.containsKey("statusMessage"), (String) message,
                body.containsKey("profileImageUrl"));
    }

    private static void allowOnly(Map<String, Object> body, Set<String> allowed) {
        for (String field : body.keySet()) {
            if (!allowed.contains(field)) {
                throw new ValidationException(field, "지원하지 않는 항목입니다. 요청에서 이 항목을 제외해 주세요.");
            }
        }
    }
}
