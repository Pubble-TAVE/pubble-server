package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.OffsetDateTime;

// 회의 구독자에게 전송하는 공통 이벤트 본문
public record MeetingWebSocketEvent<T>(
        String type,
        long meetingId,
        Long agendaId,
        T payload,
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX")
        OffsetDateTime sentAt
) {
}
