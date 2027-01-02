package com.pubble.pubble_server.domain.message.dto;

import jakarta.validation.constraints.NotNull;

public record ReadMessageRequest(
        @NotNull(message = "마지막으로 읽은 메시지 ID는 필수입니다.")
        Long lastReadMessageId
) {
}
