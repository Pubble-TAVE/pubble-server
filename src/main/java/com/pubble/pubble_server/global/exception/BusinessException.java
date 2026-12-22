package com.pubble.pubble_server.global.exception;

import lombok.Getter;

// 비즈니스 규칙 위반 예외의 기반 클래스. GlobalExceptionHandler가 ErrorCode로 응답을 만든다
// data는 에러 응답에 추가 정보가 필요할 때만 쓴다 (예: 팀원이 아닌 회원 ID 목록). 없으면 응답에서 빠진다
@Getter
public abstract class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Object data;

    protected BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage());
    }

    protected BusinessException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    protected BusinessException(ErrorCode errorCode, Object data) {
        this(errorCode, errorCode.getMessage(), data);
    }

    private BusinessException(ErrorCode errorCode, String message, Object data) {
        super(message);
        this.errorCode = errorCode;
        this.data = data;
    }
}
