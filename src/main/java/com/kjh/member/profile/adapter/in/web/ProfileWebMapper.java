package com.kjh.member.profile.adapter.in.web;

import com.kjh.member.common.adapter.in.web.ValidationException;
import com.kjh.member.profile.application.domain.model.Handle;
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
            throw new ValidationException("accountId", "회원 UUID 형식을 확인해 주세요.");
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
        allowOnly(body, Set.of("nickname", "loginId"));
        return nickname(body.get("nickname"));
    }

    static Handle handle(String value) {
        try {
            return new Handle(value);
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("handle", "회원 주소는 영문·숫자 4~20자 또는 회원 UUID로 입력해 주세요.");
        }
    }

    // Social accounts have no loginId, so an absent or null loginId gives the account UUID as the handle.
    static Handle initialHandle(UUID accountId, Map<String, Object> body) {
        Object loginId = body.get("loginId");
        if (loginId != null && !(loginId instanceof String)) {
            throw new ValidationException("loginId", "로그인 아이디는 문자열 또는 null로 입력해 주세요.");
        }
        try {
            return Handle.of(accountId, (String) loginId);
        } catch (IllegalArgumentException exception) {
            throw new ValidationException("loginId", exception.getMessage());
        }
    }

    static ProfileChanges changes(Map<String, Object> body) {
        allowOnly(body, Set.of("nickname", "statusMessage", "profileMediaId"));
        Nickname nickname = body.containsKey("nickname") ? nickname(body.get("nickname")) : null;
        Object message = body.get("statusMessage");
        if (message != null && !(message instanceof String)) {
            throw new ValidationException("statusMessage", "상태 메시지는 문자열 또는 null로 입력해 주세요.");
        }
        if (message instanceof String text && text.codePointCount(0, text.length()) > 100) {
            throw new ValidationException("statusMessage", "상태 메시지는 100자 이내로 입력해 주세요.");
        }
        Object media = body.get("profileMediaId");
        return new ProfileChanges(nickname, body.containsKey("statusMessage"), (String) message,
                body.containsKey("profileMediaId"), media == null ? null : profileMediaId(media));
    }

    private static UUID profileMediaId(Object value) {
        try {
            if (value instanceof String text) {
                UUID uuid = UUID.fromString(text);
                if (uuid.toString().equalsIgnoreCase(text)) {
                    return uuid;
                }
            }
        } catch (IllegalArgumentException ignored) {
            // Reported below with the same message as a non-string value.
        }
        throw new ValidationException("profileMediaId", "사진 번호는 UUID 문자열 또는 null로 입력해 주세요.");
    }

    private static void allowOnly(Map<String, Object> body, Set<String> allowed) {
        for (String field : body.keySet()) {
            if (!allowed.contains(field)) {
                throw new ValidationException(field, "지원하지 않는 항목입니다.");
            }
        }
    }
}
