package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 방장을 내보내려는 경우. 방장은 회의에 항상 남아 있어야 한다
public class MeetingHostCannotBeRemovedException extends BusinessException {

    public MeetingHostCannotBeRemovedException() {
        super(ErrorCode.MEETING_HOST_CANNOT_BE_REMOVED);
    }
}
