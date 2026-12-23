package com.pubble.pubble_server.domain.project.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 리더 전용 요청을 리더가 아닌 팀원이 보낸 경우. 요청 종류에 따라 메시지만 다르다
public class ProjectLeaderOnlyException extends BusinessException {

    private ProjectLeaderOnlyException(String message) {
        super(ErrorCode.PROJECT_LEADER_ONLY, message);
    }

    public static ProjectLeaderOnlyException forUpdate() {
        return new ProjectLeaderOnlyException("프로젝트 리더만 수정할 수 있습니다.");
    }

    public static ProjectLeaderOnlyException forDelete() {
        return new ProjectLeaderOnlyException("프로젝트 리더만 삭제할 수 있습니다.");
    }
}
