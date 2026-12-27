package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 방장 전용 요청을 방장이 아닌 사람이 보낸 경우. 요청 종류(수정·삭제·종료·멤버 추가·내보내기)에 따라 메시지만 다르다
public class MeetingHostOnlyException extends BusinessException {

    private MeetingHostOnlyException(String message) {
        super(ErrorCode.MEETING_HOST_ONLY, message);
    }

    public static MeetingHostOnlyException forUpdate() {
        return new MeetingHostOnlyException("회의 방장만 수정할 수 있습니다.");
    }

    public static MeetingHostOnlyException forDelete() {
        return new MeetingHostOnlyException("회의 방장만 삭제할 수 있습니다.");
    }

    public static MeetingHostOnlyException forEnd() {
        return new MeetingHostOnlyException("회의 방장만 종료할 수 있습니다.");
    }

    public static MeetingHostOnlyException forAddMember() {
        return new MeetingHostOnlyException("회의 방장만 멤버를 추가할 수 있습니다.");
    }

    public static MeetingHostOnlyException forRemoveMember() {
        return new MeetingHostOnlyException("회의 방장만 멤버를 내보낼 수 있습니다.");
    }
}
