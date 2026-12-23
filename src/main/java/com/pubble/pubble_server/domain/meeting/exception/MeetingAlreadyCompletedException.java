package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class MeetingAlreadyCompletedException extends BusinessException {

    public MeetingAlreadyCompletedException() {
        super(ErrorCode.MEETING_ALREADY_COMPLETED);
    }
}
