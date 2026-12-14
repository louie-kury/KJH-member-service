package com.kjh.member.profile.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
        summary = "닉네임 사용 가능 여부 조회",
        description = "Auth 서비스가 닉네임 중복을 확인할 때 호출하는 내부 전용 API입니다. 프런트엔드에서 이 API를 직접 호출하지 않습니다. 프런트엔드는 Auth 서비스가 제공하는 닉네임 중복 확인 API를 호출해야 합니다."
)
@Parameter(
        name = "nickname",
        in = ParameterIn.QUERY,
        description = "확인할 닉네임입니다. 한글·영문·숫자 2~10자이며 영문 대소문자는 구분하지 않습니다.",
        example = "초코보호자",
        required = true,
        schema = @Schema(pattern = "[가-힣A-Za-z0-9]{2,10}")
)
@ApiResponse(
        responseCode = "200",
        description = "닉네임 사용 가능 여부를 반환합니다. 사용 가능해도 가입 시 다시 확인합니다.",
        content = @Content(schema = @Schema(implementation = ProfileSchemas.NicknameAvailabilityResult.class))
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
public @interface NicknameAvailabilityDocumentation {}
