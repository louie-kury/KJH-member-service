package com.kjh.member.follow.adapter.in.web;

import com.kjh.member.follow.application.port.in.FollowPageResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Schema(requiredProperties = {"items", "nextCursor"})
public record FollowPageResponse(List<Member> items,
        @Schema(
                description = "다음 조회에 사용할 cursor입니다. 마지막 페이지는 null입니다.",
                types = {"string", "null"}
        ) String nextCursor) {

    static FollowPageResponse from(FollowPageResult result) {
        return new FollowPageResponse(result.items().stream().map(member -> new Member(member.accountId(),
                member.handle(), member.createdAt(), member.nickname(), member.profileImageUrl())).toList(),
                result.nextCursor());
    }

    @Schema(requiredProperties = {"accountId", "handle", "createdAt", "nickname", "profileImageUrl"})
    public record Member(UUID accountId,
            @Schema(
                    description = "상대 회원 주소입니다. 팔로우 API 경로의 handle로 사용합니다. 프로필이 없으면 null입니다.",
                    types = {"string", "null"}
            ) String handle,
            @Schema(description = "팔로우한 시각입니다. UTC 기준입니다.") Instant createdAt,
            @Schema(
                    description = "상대 닉네임입니다. 프로필이 없으면 null입니다.",
                    types = {"string", "null"}
            ) String nickname,
            @Schema(
                    description = "상대 프로필 이미지 URL입니다. 없으면 null입니다.",
                    types = {"string", "null"}
            ) String profileImageUrl) {}
}
