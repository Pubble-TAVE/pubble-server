package com.pubble.pubble_server.domain.meeting.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

// 회의 멤버 추가 요청: 추가할 회원 ID 목록 (1명 이상)
public record AddMeetingMembersRequest(
        @NotEmpty(message = "추가할 회원을 한 명 이상 지정해야 합니다.")
        List<@NotNull(message = "회원 ID는 비어 있을 수 없습니다.") Long> memberIds
) {
}
