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
        summary = "닉네임 사용 가능 여부 조회",
        description = """
                Auth 서비스 전용 API입니다. 프런트는 Auth의 닉네임 중복 확인 API를 호출합니다.
                영문 대소문자를 구분하지 않으며, 사용 가능하면 data.available은 true, 중복이면 false입니다.
                닉네임을 예약하지 않으므로 가입 시점에 중복 오류가 발생할 수 있습니다.
                """
)
@SecurityRequirement(name = "internalToken")
@SecurityRequirement(name = "authServiceKey")
@Parameter(
        name = "nickname",
        in = ParameterIn.QUERY,
        description = "확인할 닉네임입니다. 한글·영문·숫자 2~10자를 입력합니다.",
        example = "초코보호자",
        required = true,
        schema = @Schema(pattern = "[가-힣A-Za-z0-9]{2,10}")
)
@ApiResponse(
        responseCode = "200",
        description = "닉네임 사용 가능 여부를 반환합니다.",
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
