package com.pubble.pubble_server.domain.message.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SendMessageRequest(
        @NotBlank(message = "클라이언트 메시지 ID는 비어있을 수 없습니다.")
        @Size(max = 64, message = "클라이언트 메시지 ID는 64자 이하여야 합니다.")
        String clientMessageId,

        @NotBlank(message = "메시지 내용은 비어있을 수 없습니다.")
        @Size(max = 1000, message = "메시지 내용은 1,000자 이하여야 합니다.")
        String content,

        Long replyToMessageId

) {
}
