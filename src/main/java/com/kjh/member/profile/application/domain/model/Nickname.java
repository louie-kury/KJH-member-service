package com.kjh.member.profile.application.domain.model;

import java.util.Locale;
import java.util.regex.Pattern;

public record Nickname(String value) {

    private static final Pattern FORMAT = Pattern.compile("[가-힣A-Za-z0-9]{2,10}");

    public Nickname {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("닉네임은 완성된 한글, 영문, 숫자 2~10자로 입력해 주세요.");
        }
    }

    public String key() {
        return value.toLowerCase(Locale.ROOT);
    }
}
