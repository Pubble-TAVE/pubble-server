package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 종료된 회의에 할 수 없는 요청을 보낸 경우. 요청 종류(수정·종료)에 따라 메시지만 다르다
public class MeetingAlreadyCompletedException extends BusinessException {

    private MeetingAlreadyCompletedException(String message) {
        super(ErrorCode.MEETING_ALREADY_COMPLETED, message);
    }

    public static MeetingAlreadyCompletedException forUpdate() {
        return new MeetingAlreadyCompletedException("종료된 회의는 수정할 수 없습니다.");
    }

    public static MeetingAlreadyCompletedException forEnd() {
        return new MeetingAlreadyCompletedException("이미 종료된 회의입니다.");
    }
}
