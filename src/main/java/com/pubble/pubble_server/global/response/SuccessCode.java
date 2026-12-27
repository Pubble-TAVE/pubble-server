package com.pubble.pubble_server.global.response;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

// 성공 응답 코드. 도메인 이름을 앞에 붙여 관리 (예: MEETING_CREATE_SUCCESS)
@Getter
@RequiredArgsConstructor
public enum SuccessCode {

    MEMBER_REGISTER_SUCCESS(HttpStatus.CREATED, "회원가입이 완료되었습니다."),
    MEMBER_READ_SUCCESS(HttpStatus.OK, "내 정보 조회에 성공했습니다."),
    MEMBER_UPDATE_SUCCESS(HttpStatus.OK, "회원정보가 수정되었습니다."),
    AUTH_LOGIN_SUCCESS(HttpStatus.OK, "로그인에 성공했습니다."),
    AUTH_TOKEN_REISSUE_SUCCESS(HttpStatus.OK, "토큰이 재발급되었습니다."),

    PROJECT_CREATE_SUCCESS(HttpStatus.CREATED, "프로젝트가 생성되었습니다."),
    PROJECT_LIST_READ_SUCCESS(HttpStatus.OK, "프로젝트 목록 조회에 성공했습니다."),
    PROJECT_READ_SUCCESS(HttpStatus.OK, "프로젝트 조회에 성공했습니다."),
    PROJECT_UPDATE_SUCCESS(HttpStatus.OK, "프로젝트가 수정되었습니다."),
    PROJECT_DELETE_SUCCESS(HttpStatus.OK, "프로젝트가 삭제되었습니다."),

    MEETING_CREATE_SUCCESS(HttpStatus.CREATED, "회의가 생성되었습니다."),
    MEETING_LIST_READ_SUCCESS(HttpStatus.OK, "회의 목록 조회에 성공했습니다."),
    MEETING_READ_SUCCESS(HttpStatus.OK, "회의 조회에 성공했습니다."),
    MEETING_UPDATE_SUCCESS(HttpStatus.OK, "회의가 수정되었습니다."),
    MEETING_END_SUCCESS(HttpStatus.OK, "회의가 종료되었습니다."),
    MEETING_DELETE_SUCCESS(HttpStatus.OK, "회의가 삭제되었습니다."),
    MEETING_MEMBER_LIST_READ_SUCCESS(HttpStatus.OK, "회의 멤버 목록 조회에 성공했습니다."),
    MEETING_MEMBER_ADD_SUCCESS(HttpStatus.CREATED, "회의 멤버가 추가되었습니다.");

    private final HttpStatus status;
    private final String message;
}
