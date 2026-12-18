package com.pubble.pubble_server.global.exception;

import lombok.Getter;

// 비즈니스 규칙 위반 예외의 기반 클래스. GlobalExceptionHandler가 ErrorCode로 응답을 만든다
@Getter
public abstract class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    protected BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage());
    }

    protected BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
