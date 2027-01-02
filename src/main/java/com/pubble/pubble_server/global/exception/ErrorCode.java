package com.pubble.pubble_server.global.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

// 에러 코드 (HTTP·WebSocket 공통)
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    INVALID_DESTINATION(HttpStatus.BAD_REQUEST, "잘못된 구독 경로입니다."),
    NO_FIELDS_TO_UPDATE(HttpStatus.BAD_REQUEST, "수정할 항목이 없습니다."),
    NOT_PROJECT_MEMBER_INCLUDED(HttpStatus.BAD_REQUEST, "프로젝트 팀원이 아닌 회원이 포함되어 있습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증 정보가 유효하지 않습니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "리프레시 토큰이 유효하지 않습니다."),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "토큰이 만료되었습니다."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 토큰입니다."),

    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회원을 찾을 수 없습니다."),

    PROJECT_ACCESS_DENIED(HttpStatus.FORBIDDEN, "해당 프로젝트에 접근 권한이 없습니다."),
    PROJECT_LEADER_ONLY(HttpStatus.FORBIDDEN, "프로젝트 리더만 요청할 수 있습니다."),
    PROJECT_NOT_FOUND(HttpStatus.NOT_FOUND, "프로젝트를 찾을 수 없습니다."),

    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."),
    USER_ALREADY_WITHDRAWN(HttpStatus.CONFLICT, "이미 탈퇴한 사용자입니다."),

    MEETING_ACCESS_DENIED(HttpStatus.FORBIDDEN, "해당 회의에 접근 권한이 없습니다."),
    MEETING_HOST_ONLY(HttpStatus.FORBIDDEN, "회의 방장만 요청할 수 있습니다."),
    MEETING_NOT_FOUND(HttpStatus.NOT_FOUND, "회의를 찾을 수 없습니다."),
    MEETING_MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "회의 멤버를 찾을 수 없습니다."),
    MEETING_ALREADY_COMPLETED(HttpStatus.CONFLICT, "종료된 회의는 수정할 수 없습니다."),
    MEETING_HAS_ACTIVE_AGENDA(HttpStatus.CONFLICT, "진행 중인 안건을 먼저 종료해 주세요."),
    MEETING_NOT_IN_PROGRESS(HttpStatus.CONFLICT, "진행 중인 회의가 아닙니다."),
    MEETING_HOST_CANNOT_BE_REMOVED(HttpStatus.CONFLICT, "회의 방장은 내보낼 수 없습니다."),
    MEETING_HOST_CANNOT_LEAVE(HttpStatus.CONFLICT, "회의 방장은 회의를 나갈 수 없습니다."),

    REPLY_TARGET_NOT_FOUND(HttpStatus.BAD_REQUEST, "답장할 메시지를 찾을 수 없습니다."),
    MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "메시지를 찾을 수 없습니다."),

    EMAIL_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 가입된 이메일입니다."),

    INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String message;
}
