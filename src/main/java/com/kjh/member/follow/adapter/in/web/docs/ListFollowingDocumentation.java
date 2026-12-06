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
                해당 회원이 팔로우하는 회원들의 UUID·팔로우 시각·닉네임·프로필 이미지를 반환합니다.
                로그인한 사용자는 다른 회원의 목록과 수도 조회할 수 있습니다. 조회 대상 프로필이 없으면 404입니다.
                생성 시각과 관계 ID 내림차순으로 정렬합니다. nextCursor를 다음 요청의 cursor로 전달합니다.
                마지막 페이지는 nextCursor가 null입니다. cursor는 서버가 반환한 값을 그대로 사용해 주세요.
                """
)
@SecurityRequirement(name = "internalToken")
@Parameter(
        name = "accountId",
        in = ParameterIn.PATH,
        description = "조회할 회원의 Auth 계정 UUID입니다.",
        required = true,
        schema = @Schema(
                type = "string",
                format = "uuid"
        )
)
@Parameter(
        name = "limit",
        in = ParameterIn.QUERY,
        description = "한 페이지의 최대 회원 수입니다.",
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
        description = "직전 페이지가 반환한 nextCursor입니다. 첫 요청에서는 생략합니다.",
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
