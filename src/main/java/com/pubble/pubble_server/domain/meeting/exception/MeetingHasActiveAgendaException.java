package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 진행 중인 안건이 남아 있는 회의를 종료하려는 경우
public class MeetingHasActiveAgendaException extends BusinessException {

    public MeetingHasActiveAgendaException() {
        super(ErrorCode.MEETING_HAS_ACTIVE_AGENDA);
    }
}
