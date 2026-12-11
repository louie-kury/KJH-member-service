package com.kjh.member.profile.adapter.in.web.docs;

import com.kjh.member.common.adapter.in.web.ErrorResponse;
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
        summary = "회원 상태 조회",
        description = """
                Moderation 서비스가 신고 접수 전에 대상 회원의 상태를 확인합니다. 프런트에서 직접 호출하지 않습니다.
                Moderation이 직접 서명한 서비스 토큰(member-status:read)만 허용합니다.
                SUSPENDED는 정지 상태 동기화 이후 반환합니다.
                """
)
@SecurityRequirement(name = "internalToken")
@Parameter(
        name = "accountId",
        in = ParameterIn.PATH,
        description = "상태를 확인할 Auth 계정 UUID입니다.",
        required = true,
        schema = @Schema(
                type = "string",
                format = "uuid"
        )
)
@ApiResponse(
        responseCode = "200",
        description = "회원 상태를 반환합니다.",
        content = @Content(schema = @Schema(implementation = ProfileSchemas.MemberStatusResult.class))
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
        description = "프로필과 탈퇴 기록이 모두 없습니다. errorCode는 MEMBER_NOT_FOUND입니다.",
        content = @Content(schema = @Schema(implementation = ErrorResponse.class))
)
@ApiResponse(
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface MemberStatusDocumentation {}
