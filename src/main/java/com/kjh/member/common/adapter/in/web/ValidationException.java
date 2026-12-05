package com.kjh.member.common.adapter.in.web;

import java.util.List;

public final class ValidationException extends RuntimeException {

    private final List<ErrorResponse.FieldError> details;

    public ValidationException(String field, String message) {
        super(message);
        this.details = List.of(new ErrorResponse.FieldError(field, message));
    }

    public List<ErrorResponse.FieldError> details() {
        return details;
    }
}
