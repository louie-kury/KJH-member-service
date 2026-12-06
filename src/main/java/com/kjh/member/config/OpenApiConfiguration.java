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
                        .description("Member 직접 호출용 Gateway 내부 JWT입니다. Bearer 접두사 없이 입력합니다."))
                .addSecuritySchemes("authServiceKey", new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER).name("X-Auth-Service-Key")
                        .description("Gateway 경유 내부 API 호출용 Auth 서비스 키입니다. 서버 간 호출에만 사용합니다."));
        ModelConverters.getInstance().readAll(ErrorResponse.class).forEach(components::addSchemas);
        var badRequest = error("잘못된 JSON·필수 입력 누락·UUID·필드 검증 실패, 빈 수정 요청 또는 자기 팔로우입니다. "
                        + "필드 검증 실패 시 details의 field와 message를 확인해 주세요.",
                400, "VALIDATION_FAILED", "요청 본문과 필수 입력값의 형식을 확인해 주세요.");
        badRequest.getContent().get("application/json")
                .addExamples("fieldValidation", new Example().value(new ErrorResponse(
                        400, "VALIDATION_FAILED", "입력한 정보를 다시 확인해 주세요.",
                        List.of(new ErrorResponse.FieldError("profileImageUrl",
                                "프로필 이미지는 null로만 초기화할 수 있습니다. 이미지 URL 설정은 지원하지 않습니다.")))))
                .addExamples("emptyPatch", new Example().value(new ErrorResponse(
                        400, "EMPTY_PATCH", "수정할 항목을 한 개 이상 입력해 주세요.", null)))
                .addExamples("selfFollow", new Example().value(new ErrorResponse(
                        400, "SELF_FOLLOW", "자기 자신은 팔로우할 수 없습니다.", null)))
                .addExamples("invalidPageSize", new Example().value(new ErrorResponse(
                        400, "INVALID_PAGE_SIZE", "조회 개수는 1개 이상 100개 이하로 입력해 주세요.", null)))
                .addExamples("invalidCursor", new Example().value(new ErrorResponse(
                        400, "INVALID_CURSOR", "올바른 페이지 커서를 입력해 주세요.", null)));
        components.addResponses("BadRequest", badRequest)
                .addResponses("Unauthorized", error("내부 토큰 누락·중복 또는 검증 실패입니다. "
                                + "만료·서명·발급자·대상 등 세부 실패 원인은 응답에 노출하지 않습니다.",
                        401, "UNAUTHORIZED", "요청 인증 정보가 없거나 유효하지 않습니다. 인증 정보를 확인한 뒤 다시 요청해 주세요."))
                .addResponses("Forbidden", error("인증은 통과했지만 사용자·서비스 구분, 요청 경로·메서드 또는 권한이 맞지 않습니다.",
                        403, "FORBIDDEN", "이 API를 호출할 권한이 없습니다. 요청 경로와 접근 권한을 확인해 주세요."))
                .addResponses("NotFound", error("인증된 계정에 등록된 프로필이 없습니다. 프로필을 자동 생성하지 않습니다.",
                        404, "PROFILE_NOT_FOUND", "프로필을 찾을 수 없습니다."))
                .addResponses("MemberNotFound", error("요청자 또는 조회·팔로우 대상의 프로필이 없습니다.",
                        404, "MEMBER_NOT_FOUND", "요청자 또는 대상 회원의 프로필을 찾을 수 없습니다."))
                .addResponses("Conflict", error("다른 회원이 이미 사용 중인 닉네임입니다. 영문 대소문자를 구분하지 않습니다.",
                        409, "NICKNAME_ALREADY_EXISTS", "이미 사용 중인 닉네임입니다. 다른 닉네임을 입력해 주세요."))
                .addResponses("Unavailable", error("저장소 조회·저장 작업을 처리하지 못했습니다. 잠시 후 다시 요청해 주세요.",
                        503, "SERVICE_UNAVAILABLE", "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."));
        return new OpenAPI().info(new Info().title("Member API").version("v1")
                .description("Gateway 사용자 인증은 Auth RS256 토큰을 사용합니다. "
                        + "로컬 Member 직접 호출은 Gateway가 발급한 내부 JWT가 필요합니다."))
                .components(components);
    }

    private static ApiResponse error(String description, int status, String code, String message) {
        return new ApiResponse().description(description).content(new Content().addMediaType("application/json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/ErrorResponse"))
                        .addExamples("response", new Example().value(new ErrorResponse(status, code, message, null)))));
    }
}
