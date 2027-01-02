package com.pubble.pubble_server.domain.message.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class ReplyTargetNotFoundException extends BusinessException {
    public ReplyTargetNotFoundException() {
        super(ErrorCode.REPLY_TARGET_NOT_FOUND);
    }
}
