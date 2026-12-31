package com.pubble.pubble_server.domain.message.entity;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@Table(name = "tb_message",
        uniqueConstraints = @UniqueConstraint(name = "uk_message_client_message_id",
                columnNames = {
                        "meeting_id",
                        "sender_member_id",
                        "client_message_id"
                })

)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meeting_id", nullable = false)
    private Meeting meeting;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agenda_id")
    private Agenda agenda;

    @Enumerated(EnumType.STRING)
    @Column(name = "sender_type", nullable = false)
    private SenderType senderType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_member_id")
    private Member sender;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reply_to_message_id")
    private Message replyTo;

    @Column(name = "client_message_id", length = 64)
    private String clientMessageId;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Column(name = "c_date", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    @Column(name = "metadata_json", columnDefinition = "JSON")
    private String metadataJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "message_type", nullable = false)
    private MessageType messageType;

    public static Message text(Meeting meeting, Agenda agenda, Member sender, Message replyTo,
                               String clientMessageId, String content, LocalDateTime now) {
        Message message = new Message();
        message.meeting = meeting;
        message.agenda = agenda;
        message.senderType = SenderType.MEMBER;
        message.sender = sender;
        message.replyTo = replyTo;
        message.clientMessageId = clientMessageId;
        message.content = content;
        message.createdAt = now;
        message.messageType = MessageType.TEXT;
        return message;
    }
}
