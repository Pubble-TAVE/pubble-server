package com.pubble.pubble_server.domain.meeting.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

import java.util.List;

// 회의 멤버로 지정한 회원 중 프로젝트 팀원이 아닌 사람이 있는 경우. 응답 data에 해당 ID 목록을 담는다
public class NotProjectMemberIncludedException extends BusinessException {

    public NotProjectMemberIncludedException(List<Long> invalidMemberIds) {
        super(ErrorCode.NOT_PROJECT_MEMBER_INCLUDED, new InvalidMemberIds(invalidMemberIds));
    }

    public record InvalidMemberIds(List<Long> invalidMemberIds) {
    }
}
