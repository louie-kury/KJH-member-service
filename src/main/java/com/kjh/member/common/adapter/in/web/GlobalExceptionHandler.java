package com.kjh.member.common.adapter.in.web;

import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.profile.application.domain.model.ProfileException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public final class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ErrorResponse> validation(ValidationException exception) {
        return ResponseEntity.badRequest().body(new ErrorResponse(
                400, "VALIDATION_FAILED", "입력한 정보를 다시 확인해 주세요.", exception.details()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> malformedRequest() {
        return error(400, "VALIDATION_FAILED", "요청 본문과 필수 입력값의 형식을 확인해 주세요.");
    }

    @ExceptionHandler(ProfileException.class)
    ResponseEntity<ErrorResponse> profile(ProfileException exception) {
        return switch (exception.reason()) {
            case PROFILE_NOT_FOUND -> error(404, exception.reason().name(), "프로필을 찾을 수 없습니다.");
            case NICKNAME_ALREADY_EXISTS -> error(409, exception.reason().name(),
                    "이미 사용 중인 닉네임입니다. 다른 닉네임을 입력해 주세요.");
            case EMPTY_PATCH -> error(400, exception.reason().name(), "수정할 항목을 한 개 이상 입력해 주세요.");
            case SERVICE_UNAVAILABLE -> error(503, exception.reason().name(),
                    "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
        };
    }

    @ExceptionHandler(FollowException.class)
    ResponseEntity<ErrorResponse> follow(FollowException exception) {
        return switch (exception.reason()) {
            case SELF_FOLLOW -> error(400, exception.reason().name(), "자기 자신은 팔로우할 수 없습니다.");
            case MEMBER_NOT_FOUND -> error(404, exception.reason().name(), "요청자 또는 대상 회원의 프로필을 찾을 수 없습니다.");
            case INVALID_PAGE_SIZE -> error(400, exception.reason().name(), "조회 개수는 1개 이상 100개 이하로 입력해 주세요.");
            case INVALID_CURSOR -> error(400, exception.reason().name(), "올바른 페이지 커서를 입력해 주세요.");
            case SERVICE_UNAVAILABLE -> error(503, exception.reason().name(),
                    "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
        };
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception exception) {
        if (exception instanceof org.springframework.web.ErrorResponse response) {
            return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders()).body(
                    new ErrorResponse(
                            response.getStatusCode().value(), "HTTP_ERROR", "요청을 처리할 수 없습니다.", null));
        }
        LOGGER.error("Unexpected request failure ({})", exception.getClass().getSimpleName());
        return error(500, "INTERNAL_SERVER_ERROR", "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    private static ResponseEntity<ErrorResponse> error(
            int status, String code, String message) {
        return ResponseEntity.status(status).body(
                new ErrorResponse(status, code, message, null));
    }
}
