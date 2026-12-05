package com.kjh.member.common.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(int code, String errorCode, String message, List<FieldError> details) {

    public record FieldError(String field, String message) {}
}
