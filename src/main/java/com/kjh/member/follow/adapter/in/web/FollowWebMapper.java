package com.kjh.member.follow.adapter.in.web;

import com.kjh.member.common.adapter.in.web.ValidationException;
import com.kjh.member.profile.application.domain.model.Handle;

final class FollowWebMapper {

    private FollowWebMapper() {}

    static Handle handle(String field, String value) {
        try {
            return new Handle(value);
        } catch (IllegalArgumentException exception) {
            throw new ValidationException(field, "회원 주소는 영문·숫자 4~20자 또는 회원 UUID로 입력해 주세요.");
        }
    }
}
