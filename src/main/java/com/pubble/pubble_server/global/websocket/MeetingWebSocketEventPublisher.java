package com.pubble.pubble_server.global.websocket;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneId;

// 공개 이벤트를 해당 회의 토픽으로 전송한다
@Component
@RequiredArgsConstructor
public class MeetingWebSocketEventPublisher {

    private static final String MEETING_TOPIC_PREFIX = "/topic/meetings/";
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final SimpMessagingTemplate messagingTemplate;

    public <T> void publish(String type, long meetingId, Long agendaId, T payload) {
        MeetingWebSocketEvent<T> event = new MeetingWebSocketEvent<>(
                type, meetingId, agendaId, payload, OffsetDateTime.now(KST)
        );
        messagingTemplate.convertAndSend(MEETING_TOPIC_PREFIX + meetingId, event);
    }
}
