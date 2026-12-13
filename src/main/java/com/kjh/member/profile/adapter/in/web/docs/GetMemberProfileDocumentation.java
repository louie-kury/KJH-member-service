package com.kjh.member.profile.adapter.in.web.docs;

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
        summary = "회원 프로필 조회",
        description = """
                회원 주소(handle)로 다른 회원의 프로필을 조회합니다. 로그인한 회원만 호출할 수 있습니다.

                **handle 얻는 방법**
                - 내 handle: `GET /api/members/me` 응답의 `handle`
                - 다른 회원 handle: 프로필 응답의 `handle`

                **handle 형식**
                - 일반 가입 회원: 로그인 아이디(영문·숫자 4~20자). 예: `caregiver01`
                - 소셜 가입 회원: 계정 UUID. 예: `3f9a2c1e-7b4d-4e8a-9c21-5d6f0a1b2c3d`
                - 영문 대소문자는 구분하지 않습니다. `Caregiver01`과 `caregiver01`은 같은 회원입니다.

                형식이 맞지 않으면 400, 해당 회원이 없거나 탈퇴했으면 404를 반환합니다.
                """
)
@SecurityRequirement(name = "internalToken")
@Parameter(
        name = "handle",
        description = "조회할 회원의 주소입니다. 로그인 아이디 또는 계정 UUID입니다.",
        in = ParameterIn.PATH,
        required = true,
        example = "caregiver01",
        schema = @Schema(type = "string")
)
@ApiResponse(
        responseCode = "200",
        description = "회원 프로필을 반환합니다.",
        content = @Content(
                schema = @Schema(implementation = ProfileSchemas.ProfileResult.class),
                examples = {
                        @ExampleObject(name = "일반 가입 회원", value = """
                                {
                                  "code": 200,
                                  "data": {
                                    "accountId": "a1b2c3d4-0000-4000-8000-000000000001",
                                    "handle": "caregiver01",
                                    "nickname": "초코보호자",
                                    "statusMessage": "산책 좋아해요",
                                    "profileMedia": null
                                  }
                                }
                                """),
                        @ExampleObject(name = "소셜 가입 회원", value = """
                                {
                                  "code": 200,
                                  "data": {
                                    "accountId": "3f9a2c1e-7b4d-4e8a-9c21-5d6f0a1b2c3d",
                                    "handle": "3f9a2c1e-7b4d-4e8a-9c21-5d6f0a1b2c3d",
                                    "nickname": "영희",
                                    "statusMessage": null,
                                    "profileMedia": null
                                  }
                                }
                                """)
                }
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
public @interface GetMemberProfileDocumentation {}
