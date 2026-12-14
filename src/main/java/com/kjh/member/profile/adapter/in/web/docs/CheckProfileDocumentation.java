package com.kjh.member.profile.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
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
        summary = "회원 프로필 존재 확인",
        description = "Auth가 계정 UUID로 프로필 존재 여부를 확인하는 내부 API입니다. 프론트에서 직접 호출하지 않습니다."
)
@SecurityRequirement(name = "internalToken")
@SecurityRequirement(name = "authServiceKey")
@Parameter(
        name = "accountId",
        in = ParameterIn.PATH,
        description = "확인할 Auth 계정 UUID입니다.",
        example = "a1b2c3d4-0000-4000-8000-000000000001",
        required = true,
        schema = @Schema(type = "string", format = "uuid")
)
@ApiResponse(
        responseCode = "204",
        description = "프로필이 존재합니다. 응답 본문은 없습니다.",
        content = @Content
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
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface CheckProfileDocumentation {}
