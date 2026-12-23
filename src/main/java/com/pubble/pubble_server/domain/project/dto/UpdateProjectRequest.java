package com.pubble.pubble_server.domain.project.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 프로젝트 수정 요청. 보낸 필드만 수정하므로 생략(null)은 허용하고, 보낸 이름이 비어 있으면 거절
public record UpdateProjectRequest(
        @Pattern(regexp = "(?s).*\\S.*", message = "프로젝트 이름은 비어 있을 수 없습니다.")
        @Size(max = 100, message = "프로젝트 이름은 100자 이하여야 합니다.")
        String name,

        @Size(max = 500, message = "프로젝트 설명은 500자 이하여야 합니다.")
        String description
) {

    public boolean hasNoFields() {
        return name == null && description == null;
    }
}
