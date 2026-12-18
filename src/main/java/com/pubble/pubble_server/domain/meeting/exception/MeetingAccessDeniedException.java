package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

public class MeetingAccessDeniedException extends BusinessException {

    public MeetingAccessDeniedException() {
        super(ErrorCode.MEETING_ACCESS_DENIED);
    }
}
