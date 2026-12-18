package com.pubble.pubble_server.global.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pubble.pubble_server.global.exception.ErrorCode;

import java.util.List;

// 공통 응답 형식. data·errors는 값이 있을 때만 포함 (data 안의 필드는 null이어도 그대로 출력)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
        int status,
        boolean success,
        String code,
        String message,
        T data,
        List<FieldErrorDetail> errors
) {

    public static ApiResponse<Void> error(ErrorCode errorCode, String message) {
        return new ApiResponse<>(errorCode.getStatus().value(), false, errorCode.name(), message, null, null);
    }

    public static ApiResponse<Void> error(ErrorCode errorCode, List<FieldErrorDetail> errors) {
        return new ApiResponse<>(errorCode.getStatus().value(), false, errorCode.name(), errorCode.getMessage(), null, errors);
    }

    public record FieldErrorDetail(String field, String reason) {
    }
}
