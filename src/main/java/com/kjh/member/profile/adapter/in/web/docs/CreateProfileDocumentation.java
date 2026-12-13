package com.kjh.member.profile.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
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
        summary = "초기 프로필 생성",
        description = """
                회원가입 시 Auth 서비스가 프로필을 생성합니다. 프런트에서 직접 호출하지 않습니다.
                이미 프로필이 있으면 기존 정보를 유지합니다.
                닉네임이 겹치면 `NICKNAME_ALREADY_EXISTS`, 회원 주소가 겹치면 `HANDLE_ALREADY_EXISTS`로 409를 반환합니다.
                """
)
@SecurityRequirement(name = "internalToken")
@SecurityRequirement(name = "authServiceKey")
@Parameter(
        name = "accountId",
        in = ParameterIn.PATH,
        description = "프로필을 생성할 Auth 계정 UUID입니다.",
        required = true,
        schema = @Schema(
                type = "string",
                format = "uuid"
        )
)
@RequestBody(
        required = true,
        content = @Content(schema = @Schema(implementation = ProfileSchemas.CreateProfileRequest.class))
)
@ApiResponse(
        responseCode = "201",
        description = "프로필을 생성하고 초기 프로필을 반환합니다.",
        content = @Content(schema = @Schema(implementation = ProfileSchemas.ProfileResult.class))
)
@ApiResponse(
        responseCode = "204",
        description = "기존 프로필을 유지합니다. 응답 본문은 없습니다.",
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
        responseCode = "409",
        ref = "#/components/responses/Conflict"
)
@ApiResponse(
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface CreateProfileDocumentation {}
