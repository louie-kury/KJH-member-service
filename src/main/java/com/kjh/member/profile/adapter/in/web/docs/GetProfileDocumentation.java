package com.kjh.member.profile.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
        summary = "내 프로필 조회",
        description = """
                로그인한 회원의 프로필을 조회합니다. 회원 ID를 별도로 입력하지 않습니다.
                설정하지 않은 상태 메시지·프로필 이미지는 null이며, 프로필이 없으면 404를 반환합니다.
                """
)
@SecurityRequirement(name = "internalToken")
@ApiResponse(
        responseCode = "200",
        description = "본인 프로필을 반환합니다.",
        content = @Content(schema = @Schema(implementation = ProfileSchemas.ProfileResult.class))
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
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface GetProfileDocumentation {}
