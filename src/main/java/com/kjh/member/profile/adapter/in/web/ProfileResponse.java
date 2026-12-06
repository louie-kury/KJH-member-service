package com.kjh.member.profile.adapter.in.web;

import com.kjh.member.profile.application.domain.model.Profile;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(requiredProperties = {"accountId", "nickname", "statusMessage", "profileImageUrl"})
public record ProfileResponse(
        @Schema(description = "Auth 계정 UUID입니다.") UUID accountId,
        @Schema(
                description = "회원 닉네임입니다.",
                example = "초코보호자"
        ) String nickname,
        @Schema(
                description = "상태 메시지입니다. 설정하지 않았으면 null입니다.",
                types = {"string", "null"}
        )
        String statusMessage,
        @Schema(
                description = "프로필 이미지 URL입니다. 설정하지 않았으면 null입니다.",
                types = {"string", "null"}
        )
        String profileImageUrl) {

    static ProfileResponse from(Profile profile) {
        return new ProfileResponse(
                profile.accountId(), profile.nickname(), profile.statusMessage(), profile.profileImageUrl());
    }
}
