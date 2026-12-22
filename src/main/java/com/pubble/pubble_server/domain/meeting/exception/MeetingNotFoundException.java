package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class MeetingNotFoundException extends BusinessException {

    public MeetingNotFoundException() {
        super(ErrorCode.MEETING_NOT_FOUND);
    }
}
