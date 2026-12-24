package com.pubble.pubble_server.domain.member.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class PasswordMismatchException extends BusinessException {

    public PasswordMismatchException() {
        super(ErrorCode.INVALID_REQUEST, "비밀번호와 비밀번호 확인이 일치하지 않습니다.");
    }
}
