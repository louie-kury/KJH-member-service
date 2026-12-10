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
        summary = "탈퇴 회원 정리",
        description = """
                Auth 회원탈퇴 후 Auth 서비스가 호출합니다. 프런트에서 직접 호출하지 않습니다.
                프로필 개인정보를 제거해 비노출하고 양방향 팔로우 관계를 삭제합니다.
                같은 UUID의 재요청은 안전하며, 이후 같은 UUID의 프로필 생성·수정·팔로우는 불가능합니다.
                """
)
@SecurityRequirement(name = "internalToken")
@SecurityRequirement(name = "authServiceKey")
@Parameter(
        name = "accountId",
        in = ParameterIn.PATH,
        description = "탈퇴한 Auth 계정 UUID입니다.",
        required = true,
        schema = @Schema(
                type = "string",
                format = "uuid"
        )
)
@ApiResponse(
        responseCode = "204",
        description = "정리를 완료했습니다. 이미 정리했거나 프로필이 없던 계정도 같습니다. 응답 본문은 없습니다.",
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
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface WithdrawProfileDocumentation {}
