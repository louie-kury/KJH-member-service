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
                저장된 관계를 기준으로 followersCount와 followingCount를 반환합니다.
                두 집계 사이에 관계가 변경되면 각 수의 기준 시점이 다를 수 있습니다.
                로그인한 사용자는 다른 회원의 목록과 수도 조회할 수 있습니다. 조회 대상 프로필이 없으면 404입니다.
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
