package com.kjh.member.follow.adapter.in.web;

import com.kjh.member.follow.application.port.in.FollowPageResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(requiredProperties = {"items", "nextCursor"})
public record FollowPageResponse(List<Member> items,
        @Schema(
                description = "다음 요청의 cursor로 전달합니다. 마지막 페이지는 null입니다.",
                types = {"string", "null"}
        ) String nextCursor) {

    static FollowPageResponse from(FollowPageResult result) {
        return new FollowPageResponse(result.items().stream().map(member -> new Member(member.accountId(),
                member.createdAt(), member.nickname(), member.profileImageUrl())).toList(), result.nextCursor());
    }

    @Schema(requiredProperties = {"accountId", "createdAt", "nickname", "profileImageUrl"})
    public record Member(UUID accountId,
            @Schema(description = "이 팔로우 관계가 생성된 UTC 시각입니다. 밀리초 정밀도입니다.") Instant createdAt,
            @Schema(
                    description = "상대 회원의 닉네임입니다. 프로필이 없으면 null입니다.",
                    types = {"string", "null"}
            ) String nickname,
            @Schema(
                    description = "상대 회원의 프로필 이미지 URL입니다. 이미지 또는 프로필이 없으면 null입니다.",
                    types = {"string", "null"}
            ) String profileImageUrl) {}
}
