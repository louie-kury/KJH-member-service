package com.kjh.member.profile.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
        summary = "내 프로필 수정 (본인 전용)",
        description = "로그인한 회원의 프로필에서 바꿀 항목만 보냅니다. 수정 대상은 인증된 본인으로 정하며 handle은 보내지 않습니다. 상태 메시지·사진은 null로 삭제합니다."
)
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
