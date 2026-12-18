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

    public static <T> ApiResponse<T> success(SuccessCode successCode, T data) {
        return new ApiResponse<>(successCode.getStatus().value(), true, successCode.name(), successCode.getMessage(), data, null);
    }

    public static ApiResponse<Void> error(ErrorCode errorCode, String message) {
        return new ApiResponse<>(errorCode.getStatus().value(), false, errorCode.name(), message, null, null);
    }

    // 에러에 추가 정보(data)를 담는 경우. data가 null이면 응답에서 빠진다
    public static ApiResponse<Object> error(ErrorCode errorCode, String message, Object data) {
        return new ApiResponse<>(errorCode.getStatus().value(), false, errorCode.name(), message, data, null);
    }

    public static ApiResponse<Void> error(ErrorCode errorCode, List<FieldErrorDetail> errors) {
        return new ApiResponse<>(errorCode.getStatus().value(), false, errorCode.name(), errorCode.getMessage(), null, errors);
    }

    public record FieldErrorDetail(String field, String reason) {
    }
}
