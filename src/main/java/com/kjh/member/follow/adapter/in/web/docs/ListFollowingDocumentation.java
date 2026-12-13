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
        summary = "회원 팔로잉 목록 조회",
        description = """
                이 회원이 팔로우하는 사람을 최근 팔로우한 순서로 조회합니다.
                로그인 후 다른 회원의 목록도 볼 수 있습니다.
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
@Parameter(
        name = "limit",
        in = ParameterIn.QUERY,
        description = "조회 개수입니다. 기본 20개, 최대 100개입니다.",
        schema = @Schema(
                type = "integer",
                minimum = "1",
                maximum = "100",
                defaultValue = "20"
        )
)
@Parameter(
        name = "cursor",
        in = ParameterIn.QUERY,
        description = "이전 응답의 nextCursor입니다. 첫 조회에서는 생략합니다.",
        schema = @Schema(type = "string")
)
@ApiResponse(
        responseCode = "200",
        description = "회원 목록과 다음 페이지 커서를 반환합니다.",
        content = @Content(schema = @Schema(implementation = FollowSchemas.FollowPageResult.class))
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
public @interface ListFollowingDocumentation {}
