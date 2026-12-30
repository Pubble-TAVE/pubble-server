package com.pubble.pubble_server.domain.message.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pubble.pubble_server.global.websocket.MeetingWebSocketEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 메시지 저장이 커밋된 뒤 회의 구독자에게 알린다
@Component
@RequiredArgsConstructor
public class MessageCreatedEventListener {

    private final MeetingWebSocketEventPublisher publisher;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMessageCreated(MessageCreatedEvent event) {
        publisher.publish("MESSAGE_CREATED", event.meetingId(), event.agendaId(),
                new Payload(event.message(), event.clientMessageId()));
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Payload(MessageCreatedEvent.MessageSnapshot message, String clientMessageId) {
    }
}
