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
        summary = "회원 팔로워·팔로잉 수 조회",
        description = """
                이 회원의 팔로워 수와 팔로잉 수를 조회합니다. 로그인 후 다른 회원의 수도 볼 수 있습니다.
                """
)
@SecurityRequirement(name = "internalToken")
@Parameter(
        name = "handle",
        in = ParameterIn.PATH,
        description = """
                조회할 회원의 주소(handle)입니다. 로그인 아이디 또는 계정 UUID이며 영문 대소문자를 구분하지 않습니다.
                본인 목록은 GET /api/members/me 응답의 handle을 넣습니다.
                """,
        required = true,
        example = "caregiver01",
        schema = @Schema(type = "string")
)
@ApiResponse(
        responseCode = "200",
        description = "팔로워 수와 팔로잉 수를 반환합니다.",
        content = @Content(schema = @Schema(implementation = FollowSchemas.FollowCountsResponse.class))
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
        ref = "#/components/responses/MemberNotFound"
)
@ApiResponse(
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface FollowCountsDocumentation {}
