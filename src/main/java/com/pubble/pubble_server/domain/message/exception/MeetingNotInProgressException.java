package com.pubble.pubble_server.domain.message.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class MeetingNotInProgressException extends BusinessException {
    public MeetingNotInProgressException(){
        super(ErrorCode.MEETING_NOT_IN_PROGRESS);
    }
}
