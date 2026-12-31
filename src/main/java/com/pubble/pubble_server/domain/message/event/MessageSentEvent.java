package com.pubble.pubble_server.domain.message.event;

import com.pubble.pubble_server.domain.message.entity.Message;

import java.time.LocalDateTime;

public record MessageSentEvent(
        Long messageId,
        Long meetingId,
        Long agendaId,
        Long senderMemberId,
        String clientMessageId,
        String content,
        Long replyToMessageId,
        LocalDateTime createdAt
) {
    public static MessageSentEvent from(Message message) {
        return new MessageSentEvent(
                message.getId(),
                message.getMeeting().getId(),
                message.getAgenda() == null ? null : message.getAgenda().getId(),
                message.getSender().getId(),
                message.getClientMessageId(),
                message.getContent(),
                message.getReplyTo() == null ? null : message.getReplyTo().getId(),
                message.getCreatedAt()
        );
    }
}
