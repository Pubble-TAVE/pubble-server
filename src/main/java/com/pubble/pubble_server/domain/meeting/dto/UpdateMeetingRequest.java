package com.pubble.pubble_server.domain.meeting.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 회의 수정 요청. 보낸 필드만 수정하므로 생략(null)은 허용하고, 보낸 값이 비어 있으면 거절
public record UpdateMeetingRequest(
        @Pattern(regexp = "(?s).*\\S.*", message = "회의 이름은 비어 있을 수 없습니다.")
        @Size(max = 50, message = "회의 이름은 50자 이하여야 합니다.")
        String title
) {

    public boolean hasNoFields() {
        return title == null;
    }
}
