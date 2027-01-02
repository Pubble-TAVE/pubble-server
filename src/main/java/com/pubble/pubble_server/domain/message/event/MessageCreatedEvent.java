package com.pubble.pubble_server.domain.message.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;

// 채팅 저장 트랜잭션 안에서 등록하는 메시지 생성 이벤트
public record MessageCreatedEvent(
        long meetingId,
        Long agendaId,
        MessageSnapshot message,
        String clientMessageId
) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MessageSnapshot(
            long messageId,
            String senderType,
            Long senderMemberId,
            String messageType,
            String content,
            Long replyToMessageId,
            @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX")
            OffsetDateTime createdAt
    ) {
    }
}
