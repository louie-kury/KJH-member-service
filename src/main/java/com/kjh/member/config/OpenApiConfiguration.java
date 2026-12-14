package com.kjh.member.config;

import com.kjh.member.common.adapter.in.web.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

    @Bean
    OpenAPI memberOpenApi() {
        var components = new Components()
                .addSecuritySchemes("internalToken", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER).name("X-Internal-Token")
                        .description("Gateway 또는 Moderation 서비스가 발급한 내부 토큰입니다. Bearer 없이 입력합니다."))
                .addSecuritySchemes("authServiceKey", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER).name("X-Auth-Service-Key")
                        .description("Auth 서비스 전용 키입니다. 프런트에서는 사용하지 않습니다."));
        ModelConverters.getInstance().readAll(ErrorResponse.class).forEach(components::addSchemas);
        var badRequest = error("입력값이나 요청 형식이 올바르지 않습니다. details가 있으면 항목별 오류를 확인해 주세요.",
                400, "VALIDATION_FAILED", "요청 형식을 확인해 주세요.");
        badRequest.getContent().get("application/json")
                .addExamples("fieldValidation", new Example().value(new ErrorResponse(
                        400, "VALIDATION_FAILED", "입력값을 확인해 주세요.",
                        List.of(new ErrorResponse.FieldError("profileMediaId",
                                "사진 번호는 UUID 문자열 또는 null로 입력해 주세요.")))))
                .addExamples("emptyPatch", new Example().value(new ErrorResponse(
                        400, "EMPTY_PATCH", "수정할 항목을 한 개 이상 입력해 주세요.", null)))
                .addExamples("invalidProfileMedia", new Example().value(new ErrorResponse(
                        400, "INVALID_PROFILE_MEDIA", "사용할 수 없는 프로필 사진입니다.", null)))
                .addExamples("selfFollow", new Example().value(new ErrorResponse(
                        400, "SELF_FOLLOW", "자기 자신은 팔로우할 수 없습니다.", null)))
                .addExamples("invalidPageSize", new Example().value(new ErrorResponse(
                        400, "INVALID_PAGE_SIZE", "limit은 1~100으로 입력해 주세요.", null)))
                .addExamples("invalidCursor", new Example().value(new ErrorResponse(
                        400, "INVALID_CURSOR", "페이지 정보가 올바르지 않습니다. 목록을 다시 조회해 주세요.", null)));
        components.addResponses("BadRequest", badRequest)
                .addResponses("Unauthorized", error("인증 정보가 없거나 올바르지 않습니다.",
                        401, "UNAUTHORIZED", "인증 정보가 없거나 올바르지 않습니다."))
                .addResponses("Forbidden", error("접근 권한이 없습니다.",
                        403, "FORBIDDEN", "접근 권한이 없습니다."))
                .addResponses("NotOwnHandle", notOwnHandle())
                .addResponses("NotFound", error("회원 프로필이 없습니다.",
                        404, "PROFILE_NOT_FOUND", "프로필을 찾을 수 없습니다."))
                .addResponses("MemberNotFound", error("본인 또는 대상 회원의 프로필이 없습니다.",
                        404, "MEMBER_NOT_FOUND", "회원 프로필을 찾을 수 없습니다."))
                .addResponses("Conflict", error("이미 사용 중인 닉네임입니다. 영문 대소문자는 구분하지 않습니다.",
                        409, "NICKNAME_ALREADY_EXISTS", "이미 사용 중인 닉네임입니다."))
                .addResponses("Unavailable", error("일시적인 오류입니다. 잠시 후 다시 시도해 주세요.",
                        503, "SERVICE_UNAVAILABLE", "요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."));
        return new OpenAPI().info(new Info().title("Member API").version("v1")
                .description("""
                        회원 프로필과 팔로우 API입니다. Gateway를 통해 호출합니다.
                        공개 프로필·팔로워·팔로잉 목록·수는 로그인 없이 조회할 수 있습니다. 내 정보 조회·수정과 팔로우·취소는 로그인이 필요합니다.

                        ### handle이란?
                        회원을 식별하는 주소 값으로, API 경로의 {handle}에 사용합니다.
                        - 일반 가입 회원: 로그인 아이디(영문·숫자 4~20자). 예: caregiver01
                        - 소셜 가입 회원: 계정 UUID. 예: 3f9a2c1e-7b4d-4e8a-9c21-5d6f0a1b2c3d
                        - 내 handle: GET /api/members/me 응답의 handle
                        - 다른 회원 handle: 프로필 또는 팔로워·팔로잉 목록 응답의 handle
                        - 영문 대소문자는 구분하지 않습니다. 기존 회원의 handle이 null이면 handle을 쓰는 기능을 숨겨 주세요.
                        """))
                .components(components);
    }

    private static ApiResponse notOwnHandle() {
        var response = error("""
                경로의 handle이 로그인한 회원의 것이 아니거나, 회원 토큰이 아닌 서비스 토큰으로 요청했습니다.
                데이터는 바뀌지 않습니다.""", 403, "FORBIDDEN", "본인 회원 주소로만 요청할 수 있습니다.");
        response.getContent().get("application/json").addExamples("serviceToken", new Example().value(
                new ErrorResponse(403, "FORBIDDEN", "접근 권한이 없습니다.", null)));
        return response;
    }

    private static ApiResponse error(String description, int status, String code, String message) {
        return new ApiResponse().description(description).content(new Content().addMediaType("application/json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse"))
                        .addExamples("response", new Example().value(new ErrorResponse(status, code, message, null)))));
    }
}
