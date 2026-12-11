package com.kjh.member.follow.adapter.in.web;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = {"following"})
public record FollowResponse(
        @Schema(description = "요청 처리 후 대상 회원을 팔로우하는 상태입니다.", example = "true")
        boolean following) {}
