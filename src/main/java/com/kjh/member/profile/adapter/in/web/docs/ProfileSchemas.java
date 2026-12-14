package com.kjh.member.profile.adapter.in.web.docs;

import com.kjh.member.profile.adapter.in.web.ProfileResponse;
import io.swagger.v3.oas.annotations.media.Schema;

public final class ProfileSchemas {

    private ProfileSchemas() {}

    @Schema(
            name = "ProfileResult",
            requiredProperties = {"code", "data"}
    )
    public record ProfileResult(int code, ProfileResponse data) {}

    @Schema(
            name = "NicknameAvailabilityResult",
            requiredProperties = {"code", "data"}
    )
    public record NicknameAvailabilityResult(int code, Availability data) {}

    public record Availability(
            @Schema(description = "사용 가능하면 true, 중복이면 false입니다.") boolean available) {}

    @Schema(
            name = "MemberStatusResult",
            requiredProperties = {"code", "data"}
    )
    public record MemberStatusResult(int code, Status data) {}

    public record Status(
            @Schema(description = "회원 상태입니다. SUSPENDED는 정지 상태 동기화 이후 반환합니다.", allowableValues = {"ACTIVE", "WITHDRAWN", "SUSPENDED"})
            String status) {}

    @Schema(
            name = "CreateProfileRequest",
            requiredProperties = "nickname",
            additionalProperties = Schema.AdditionalPropertiesValue.FALSE
    )
    public record CreateProfileRequest(
            @Schema(
                    description = "한글·영문·숫자 2~10자의 닉네임입니다.",
                    example = "초코보호자",
                    pattern = "[가-힣A-Za-z0-9]{2,10}"
            ) String nickname,
            @Schema(
                    description = """
                            일반 가입 계정의 로그인 아이디(영문·숫자 4~20자)입니다. 회원 주소(handle)로 저장합니다.
                            소셜 가입 계정은 생략하거나 null로 보내며, 이때 계정 UUID를 회원 주소로 사용합니다.
                            """,
                    example = "caregiver01",
                    pattern = "[A-Za-z0-9]{4,20}",
                    types = {"string", "null"}
            ) String loginId) {}

    @Schema(
            name = "PatchProfileRequest",
            additionalProperties = Schema.AdditionalPropertiesValue.FALSE,
            minProperties = 1
    )
    public record PatchProfileRequest(
            @Schema(
                    description = "생략하면 유지합니다. null은 허용하지 않습니다.",
                    example = "새닉네임",
                    pattern = "[가-힣A-Za-z0-9]{2,10}"
            ) String nickname,
            @Schema(
                    description = "생략하면 유지하고 null이면 지웁니다. 최대 100자입니다.",
                    example = "산책 중입니다.",
                    types = {"string", "null"}
            ) String statusMessage,
            @Schema(
                    description = "본인이 MEMBER_PROFILE 용도로 업로드를 완료한 미디어 UUID입니다. 생략하면 유지하고 null이면 삭제합니다.",
                    example = "550e8400-e29b-41d4-a716-446655440000",
                    types = {"string", "null"},
                    format = "uuid"
            ) String profileMediaId) {}
}
