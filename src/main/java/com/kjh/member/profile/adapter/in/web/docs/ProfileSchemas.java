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

    public record Availability(boolean available) {}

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
            ) String nickname) {}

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
                    description = "생략하면 유지하고 null은 비웁니다. 최대 100 Unicode 코드 포인트입니다.",
                    example = "산책 중입니다.",
                    types = {"string", "null"}
            ) String statusMessage,
            @Schema(
                    description = "생략하면 유지합니다. 현재는 null로 초기화만 가능합니다.",
                    types = "null"
            ) String profileImageUrl) {}
}
