package com.kjh.member.profile.adapter.in.web;

import com.kjh.member.profile.application.domain.model.Profile;
import com.kjh.member.profile.application.domain.model.ProfileMedia;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(requiredProperties = {"accountId", "handle", "nickname", "statusMessage", "profileMedia"})
public record ProfileResponse(
        @Schema(description = "Auth 계정 UUID입니다.") UUID accountId,
        @Schema(
                description = """
                        회원 주소(handle)입니다. `GET /api/members/{handle}` 경로에 이 값을 넣어 프로필을 조회합니다.
                        일반 가입 회원은 로그인 아이디, 소셜 가입 회원은 계정 UUID이며 바뀌지 않습니다.
                        handle 도입 전에 가입했고 아직 백필되지 않은 회원은 null입니다.
                        null이면 프로필 공유 링크 등 handle이 필요한 기능을 숨겨 주세요.
                        """,
                example = "caregiver01",
                types = {"string", "null"}
        ) String handle,
        @Schema(
                description = "회원 닉네임입니다.",
                example = "초코보호자"
        ) String nickname,
        @Schema(
                description = "상태 메시지입니다. 설정하지 않았으면 null입니다.",
                types = {"string", "null"}
        )
        String statusMessage,
        @Schema(description = "프로필 사진입니다. 설정하지 않았으면 null입니다.", types = {"object", "null"})
        MediaRef profileMedia) {

    static ProfileResponse from(Profile profile) {
        return new ProfileResponse(profile.accountId(), profile.handle(), profile.nickname(), profile.statusMessage(),
                MediaRef.from(profile.profileMedia()));
    }

    @Schema(requiredProperties = {"mediaId", "fileName", "contentType", "fileSize", "fileUrl"})
    public record MediaRef(
            @Schema(description = "미디어 UUID입니다.") UUID mediaId,
            @Schema(description = "원본 파일 이름입니다.", example = "photo.jpg") String fileName,
            @Schema(description = "파일 형식입니다.", example = "image/jpeg") String contentType,
            @Schema(description = "파일 크기(바이트)입니다.", example = "1024") long fileSize,
            @Schema(
                    description = "사진 파일 경로입니다.",
                    example = "/media-service/api/media/550e8400-e29b-41d4-a716-446655440000/file"
            ) String fileUrl) {

        static MediaRef from(ProfileMedia media) {
            return media == null ? null : new MediaRef(
                    media.mediaId(), media.fileName(), media.contentType(), media.fileSize(), media.fileUrl());
        }
    }
}
