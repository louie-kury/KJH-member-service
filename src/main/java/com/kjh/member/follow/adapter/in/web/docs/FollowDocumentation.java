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
        summary = "회원 팔로우",
        description = """
                로그인한 회원이 상대 회원을 팔로우합니다. 두 회원의 프로필이 필요하며, 자기 자신은 팔로우할 수 없습니다.
                이미 팔로우 중이어도 성공합니다.
                """
)
@SecurityRequirement(name = "internalToken")
@Parameter(
        name = "accountId",
        in = ParameterIn.PATH,
        description = "팔로우할 회원의 UUID입니다.",
        required = true,
        schema = @Schema(
                type = "string",
                format = "uuid"
        )
)
@ApiResponse(
        responseCode = "200",
        description = "팔로우 완료. 이미 팔로우 중이어도 following은 true입니다.",
        content = @Content(
                schema = @Schema(implementation = FollowSchemas.FollowResult.class),
                examples = @ExampleObject(value = """
                        {
                          "code": 200,
                          "data": {
                            "following": true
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
public @interface FollowDocumentation {}
