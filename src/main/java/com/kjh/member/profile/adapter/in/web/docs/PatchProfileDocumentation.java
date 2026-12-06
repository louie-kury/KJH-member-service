package com.kjh.member.profile.adapter.in.web.docs;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
        summary = "내 프로필 수정",
        description = """
                본인 프로필에서 수정할 항목만 한 개 이상 보냅니다. 생략한 항목은 유지합니다.
                닉네임은 한글·영문·숫자 2~10자, 상태 메시지는 최대 100자입니다.
                상태 메시지·이미지는 null로 비울 수 있으며, 이미지 URL 설정·업로드는 지원하지 않습니다.
                성공하면 전체 프로필을 반환합니다. 닉네임 중복은 409이며 요청한 변경은 적용하지 않습니다.
                """
)
@SecurityRequirement(name = "internalToken")
@RequestBody(
        required = true,
        content = @Content(schema = @Schema(implementation = ProfileSchemas.PatchProfileRequest.class))
)
@ApiResponse(
        responseCode = "200",
        description = "수정 후 전체 프로필을 반환합니다.",
        content = @Content(schema = @Schema(implementation = ProfileSchemas.ProfileResult.class))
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
        ref = "#/components/responses/NotFound"
)
@ApiResponse(
        responseCode = "409",
        ref = "#/components/responses/Conflict"
)
@ApiResponse(
        responseCode = "503",
        ref = "#/components/responses/Unavailable"
)
public @interface PatchProfileDocumentation {}
