package com.kjh.member.common.adapter.in.web;

import com.kjh.member.follow.application.domain.model.FollowException;
import com.kjh.member.profile.application.domain.model.ProfileException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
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
                400, "VALIDATION_FAILED", "입력값을 확인해 주세요.", exception.details()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> malformedRequest() {
        return error(400, "VALIDATION_FAILED", "요청 형식을 확인해 주세요.");
    }

    @ExceptionHandler(ProfileException.class)
    ResponseEntity<ErrorResponse> profile(ProfileException exception) {
        return switch (exception.reason()) {
            case PROFILE_NOT_FOUND -> error(404, exception.reason().name(), "프로필을 찾을 수 없습니다.");
            case MEMBER_NOT_FOUND -> error(404, exception.reason().name(), "회원 프로필을 찾을 수 없습니다.");
            case NICKNAME_ALREADY_EXISTS -> error(409, exception.reason().name(),
                    "이미 사용 중인 닉네임입니다.");
            case HANDLE_ALREADY_EXISTS -> error(409, exception.reason().name(), "이미 사용 중인 회원 주소입니다.");
            case EMPTY_PATCH -> error(400, exception.reason().name(), "수정할 항목을 한 개 이상 입력해 주세요.");
            case INVALID_PROFILE_MEDIA -> error(400, exception.reason().name(), "사용할 수 없는 프로필 사진입니다.");
            case FORBIDDEN -> error(403, exception.reason().name(), "본인 회원 주소로만 요청할 수 있습니다.");
            case SERVICE_UNAVAILABLE -> error(503, exception.reason().name(),
                    "요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
        };
    }

    @ExceptionHandler(FollowException.class)
    ResponseEntity<ErrorResponse> follow(FollowException exception) {
        return switch (exception.reason()) {
            case SELF_FOLLOW -> error(400, exception.reason().name(), "자기 자신은 팔로우할 수 없습니다.");
            case MEMBER_NOT_FOUND -> error(404, exception.reason().name(), "회원 프로필을 찾을 수 없습니다.");
            case FORBIDDEN -> error(403, exception.reason().name(), "본인 회원 주소로만 요청할 수 있습니다.");
            case INVALID_PAGE_SIZE -> error(400, exception.reason().name(), "limit은 1~100으로 입력해 주세요.");
            case INVALID_CURSOR -> error(400, exception.reason().name(), "페이지 정보가 올바르지 않습니다. 목록을 다시 조회해 주세요.");
            case SERVICE_UNAVAILABLE -> error(503, exception.reason().name(),
                    "요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
        };
    }

    // Outbox writes and transaction commits fail with storage exceptions rather than a feature's exception type.
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<ErrorResponse> storageUnavailable(RuntimeException exception) {
        LOGGER.warn("Storage request failure ({})", exception.getClass().getSimpleName());
        return error(503, "SERVICE_UNAVAILABLE", "요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ErrorResponse> unexpected(Exception exception) {
        if (exception instanceof org.springframework.web.ErrorResponse response) {
            return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders()).body(
                    new ErrorResponse(
                            response.getStatusCode().value(), "HTTP_ERROR", "요청을 처리할 수 없습니다.", null));
        }
        LOGGER.error("Unexpected request failure ({})", exception.getClass().getSimpleName());
        return error(500, "INTERNAL_SERVER_ERROR", "요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    private static ResponseEntity<ErrorResponse> error(
            int status, String code, String message) {
        return ResponseEntity.status(status).body(
                new ErrorResponse(status, code, message, null));
    }
}
