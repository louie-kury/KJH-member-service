package com.kjh.member.profile.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
        summary = "내 프로필 수정",
        description = """
                내 프로필에서 바꿀 항목만 보냅니다. 보내지 않은 항목은 유지합니다.
                상태 메시지·사진은 null로 지울 수 있습니다. 사진은 미디어 서비스에 MEMBER_PROFILE 용도로 업로드한 뒤
                profileMediaId로 연결합니다. 본인 사진이 아니거나 업로드가 끝나지 않았으면 400 INVALID_PROFILE_MEDIA입니다.
                """
)
@SecurityRequirement(name = "internalToken")
@RequestBody(
        required = true,
        content = @Content(schema = @Schema(implementation = ProfileSchemas.PatchProfileRequest.class))
)
@ApiResponse(
        responseCode = "200",
        description = "수정 후 전체 프로필을 반환합니다.",
        content = @Content(schema = @Schema(implementation = ProfileSchemas.ProfileResult.class))
)
@ApiResponse(
        responseCode = "400",
        ref = "#/components/responses/BadRequest"
)
@ApiResponse(
        responseCode = "401",
        ref = "#/components/responses/Unauthorized"
)
@ApiResponse(
        responseCode = "403",
        ref = "#/components/responses/Forbidden"
)
@ApiResponse(
        responseCode = "404",
        ref = "#/components/responses/NotFound"
)
@ApiResponse(
        responseCode = "409",
        ref = "#/components/responses/Conflict"
)
@ApiResponse(
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface PatchProfileDocumentation {}
