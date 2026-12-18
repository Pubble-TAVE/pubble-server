package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 회의 멤버가 아닌 회원을 내보내려는 경우
public class MeetingMemberNotFoundException extends BusinessException {

    public MeetingMemberNotFoundException() {
        super(ErrorCode.MEETING_MEMBER_NOT_FOUND);
    }
}
