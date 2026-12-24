package com.pubble.pubble_server.domain.member.exception;

import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 내 정보 API에서 요청자의 회원 정보를 찾을 수 없을 때 발생하는 예외
public class CurrentMemberNotFoundException extends BusinessException {

    public CurrentMemberNotFoundException() {
        super(ErrorCode.USER_NOT_FOUND);
    }
}
