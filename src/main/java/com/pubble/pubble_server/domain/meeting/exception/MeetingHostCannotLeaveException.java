package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 방장이 회의를 나가려는 경우. 방장은 회의에 항상 남아 있어야 한다
public class MeetingHostCannotLeaveException extends BusinessException {

    public MeetingHostCannotLeaveException() {
        super(ErrorCode.MEETING_HOST_CANNOT_LEAVE);
    }
}
