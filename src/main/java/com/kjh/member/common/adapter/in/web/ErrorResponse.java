package com.kjh.member.common.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"code", "errorCode", "message", "details"})
public record ErrorResponse(int code, String errorCode, String message, List<FieldError> details) {

    @JsonPropertyOrder({"field", "message"})
    public record FieldError(String field, String message) {}
}
