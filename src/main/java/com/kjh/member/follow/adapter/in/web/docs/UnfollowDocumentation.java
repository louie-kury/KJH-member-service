package com.kjh.member.follow.adapter.in.web.docs;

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
        summary = "회원 언팔로우",
        description = """
                지정한 대상에 대한 본인의 팔로우 관계만 해제합니다. 반대 방향의 관계는 유지합니다.
                프로필 존재 여부를 검사하지 않으며, 이미 해제된 관계도 204를 반환합니다.
                요청자는 검증된 내부 JWT로 결정합니다. 요청 본문과 신원 헤더는 사용하지 않습니다.
                성공 응답에는 본문이 없습니다.
                """
)
@SecurityRequirement(name = "internalToken")
@Parameter(
        name = "accountId",
        in = ParameterIn.PATH,
        description = "팔로우 대상의 Auth 계정 UUID입니다.",
        required = true,
        schema = @Schema(
                type = "string",
                format = "uuid"
        )
)
@ApiResponse(
        responseCode = "204",
        description = "요청한 관계 상태를 유지합니다. 재요청도 성공하며 응답 본문은 없습니다.",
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
public @interface UnfollowDocumentation {}
