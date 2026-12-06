package com.kjh.member.follow.adapter.in.web;

import com.kjh.member.common.adapter.in.web.ValidationException;
import java.util.UUID;

final class FollowWebMapper {

    private FollowWebMapper() {}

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
}
