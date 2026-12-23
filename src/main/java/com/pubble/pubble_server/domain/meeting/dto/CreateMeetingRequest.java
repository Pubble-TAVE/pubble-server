package com.pubble.pubble_server.domain.meeting.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// 회의 생성 요청: 회의 이름 + 회의 멤버(선택, 생략하면 프로젝트 팀원 전원) + 첫 안건
public record CreateMeetingRequest(
        @NotBlank(message = "회의 이름은 비어 있을 수 없습니다.")
        @Size(max = 50, message = "회의 이름은 50자 이하여야 합니다.")
        String title,

        List<@NotNull(message = "회원 ID는 비어 있을 수 없습니다.") Long> memberIds,

        @NotNull(message = "첫 안건은 필수입니다.")
        @Valid
        FirstAgenda agenda
) {

    public record FirstAgenda(
            @NotBlank(message = "안건 제목은 비어 있을 수 없습니다.")
            @Size(max = 100, message = "안건 제목은 100자 이하여야 합니다.")
            String title
    ) {
    }
}
