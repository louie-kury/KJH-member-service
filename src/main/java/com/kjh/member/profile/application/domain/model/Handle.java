package com.kjh.member.profile.application.domain.model;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

// Public profile address: the Auth loginId for password accounts, the account UUID for social accounts.
public record Handle(String value) {

    // Same format as the Auth loginId, so neither a UUID nor "me" can be a loginId handle.
    private static final Pattern LOGIN_ID = Pattern.compile("[A-Za-z0-9]{4,20}");

    public Handle {
        if (value == null || !(LOGIN_ID.matcher(value).matches() || isUuid(value))) {
            throw new IllegalArgumentException("회원 주소 형식을 확인해 주세요.");
        }
    }

    public static Handle of(UUID accountId, String loginId) {
        if (loginId == null) {
            return new Handle(accountId.toString());
        }
        if (!LOGIN_ID.matcher(loginId).matches()) {
            throw new IllegalArgumentException("로그인 아이디는 영문·숫자 4~20자로 입력해 주세요.");
        }
        return new Handle(loginId);
    }

    // Auth compares loginIds case-insensitively, so handles are unique and looked up by this key.
    public String key() {
        return value.toLowerCase(Locale.ROOT);
    }

    private static boolean isUuid(String value) {
        try {
            return UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
