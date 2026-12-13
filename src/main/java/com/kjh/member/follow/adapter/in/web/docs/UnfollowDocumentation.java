package com.kjh.member.follow.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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
        summary = "회원 언팔로우 (본인 전용)",
        description = """
                로그인한 회원(handle)이 상대 회원(targetHandle)의 팔로우를 취소합니다. 상대가 나를 팔로우하는 관계는 유지됩니다.
                handle에는 본인 handle만 넣을 수 있고, 다른 회원의 handle이면 403 FORBIDDEN입니다.
                없는 handle·targetHandle은 404 MEMBER_NOT_FOUND입니다.
                멱등 요청입니다. 이미 취소했거나 팔로우한 적이 없어도 200과 following: false를 반환합니다.
                """
)
@SecurityRequirement(name = "internalToken")
@Parameter(
        name = "handle",
        in = ParameterIn.PATH,
        description = """
                로그인한 회원 본인의 주소(handle)입니다. GET /api/members/me 응답의 handle 값을 그대로 넣습니다.
                다른 회원의 handle이면 403 FORBIDDEN입니다.
                """,
        required = true,
        example = "caregiver01",
        schema = @Schema(type = "string")
)
@Parameter(
        name = "targetHandle",
        in = ParameterIn.PATH,
        description = "팔로우를 취소할 회원의 주소(handle)입니다. 팔로잉 목록 응답의 handle 값을 넣습니다.",
        required = true,
        example = "doglover01",
        schema = @Schema(type = "string")
)
@ApiResponse(
        responseCode = "200",
        description = "팔로우 취소 완료. 이미 취소했어도 following은 false입니다.",
        content = @Content(
                schema = @Schema(implementation = FollowSchemas.FollowResult.class),
                examples = @ExampleObject(value = """
                        {
                          "code": 200,
                          "data": {
                            "following": false
                          }
                        }
                        """)
        )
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
        ref = "#/components/responses/NotOwnHandle"
)
@ApiResponse(
        responseCode = "404",
        ref = "#/components/responses/MemberNotFound"
)
@ApiResponse(
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface UnfollowDocumentation {}
