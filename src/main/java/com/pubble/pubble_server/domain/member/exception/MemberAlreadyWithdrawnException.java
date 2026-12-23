package com.pubble.pubble_server.domain.member.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class MemberAlreadyWithdrawnException extends BusinessException {

    public MemberAlreadyWithdrawnException() {
        super(ErrorCode.USER_ALREADY_WITHDRAWN);
    }
}
