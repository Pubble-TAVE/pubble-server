package com.pubble.pubble_server.domain.message.service;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.agenda.repository.AgendaRepository;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.exception.MeetingNotFoundException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.meeting.service.MeetingAccessValidator;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.message.dto.ReadMessageRequest;
import com.pubble.pubble_server.domain.message.dto.SendMessageRequest;
import com.pubble.pubble_server.domain.message.entity.Message;
import com.pubble.pubble_server.domain.message.event.MessageCreatedEvent;
import com.pubble.pubble_server.domain.message.exception.MeetingNotInProgressException;
import com.pubble.pubble_server.domain.message.exception.MessageNotFoundException;
import com.pubble.pubble_server.domain.message.exception.ReplyTargetNotFoundException;
import com.pubble.pubble_server.domain.message.repository.MessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MessageService {

    private final MeetingRepository meetingRepository;
    private final MeetingAccessValidator meetingAccessValidator;
    private final AgendaRepository agendaRepository;
    private final MemberRepository memberRepository;
    private final MessageRepository messageRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final MeetingMemberRepository meetingMemberRepository;

    // 답장이 아니면 null, 답장이면 대상을 find, 없으면 에러
    private Message findReplyTarget(Long meetingId, Long replyToMessageId) {
        if (replyToMessageId == null) {
            return null;
        }
        return
                messageRepository.findByIdAndMeeting_Id(replyToMessageId, meetingId).orElseThrow(ReplyTargetNotFoundException::new);
    }

    // 저장한 메시지를 구독자에게 보낼 이벤트로 바꾼다
    private MessageCreatedEvent toCreatedEvent(Message message) {
        return new MessageCreatedEvent(
                message.getMeeting().getId(),
                message.getAgenda() == null ? null : message.getAgenda().getId(),
                new MessageCreatedEvent.MessageSnapshot(
                        message.getId(),
                        message.getSenderType().name(),
                        message.getSender().getId(),
                        message.getMessageType().name(),
                        message.getContent(),
                        message.getReplyTo() == null ? null : message.getReplyTo().getId(),
                        message.getCreatedAt().atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime()
                ),
                message.getClientMessageId()
        );
    }

    // 초 단위 맞추기
    private LocalDateTime now() {
        return
                LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }

    // 회의를 잠그고 조회해, 회의 종료나 같은 메시지의 재전송이 동시에 들어와도 하나씩 차례로 처리한다
    @Transactional
    public void sendMessage(Long memberId, Long meetingId, SendMessageRequest request) {
        // 1. 회의 존재 유무
        Meeting meeting = meetingRepository.findActiveByIdForUpdate(meetingId).orElseThrow(MeetingNotFoundException::new);

        // 2. 이 회의의 멤버인지 여부
        meetingAccessValidator.validateMember(meetingId, memberId);

        // 3. 아직 진행 중인지 여부
        if (meeting.isCompleted()) {
            throw new MeetingNotInProgressException();
        }

        // 4. 이미 저장된 메시지를 보냈는지 여부
        if (messageRepository.existsByMeeting_IdAndSender_IdAndClientMessageId(meetingId, memberId, request.clientMessageId())) {
            return;
        }

        // 5. 답장 대상과 진행 중인 안건 찾기
        Message replyTo = findReplyTarget(meetingId, request.replyToMessageId());
        Agenda agenda = agendaRepository.findFirstByMeeting_IdAndStatusOrderByIdAsc(meetingId, AgendaStatus.IN_PROGRESS).orElse(null);

        // 6. 저장
        Message message = messageRepository.save(Message.text(meeting, agenda, memberRepository.getReferenceById(memberId), replyTo, request.clientMessageId(), request.content(), now()));

        // 7. 알림
        eventPublisher.publishEvent(toCreatedEvent(message));
    }

    @Transactional
    public void readMessage(Long memberId, Long meetingId, ReadMessageRequest request) {
        // 1. 회의 존재 유무
        meetingRepository.findByIdAndDeletedAtIsNull(meetingId).orElseThrow(MeetingNotFoundException::new);
        // 2. 이 회의의 멤버인지 여부
        meetingAccessValidator.validateMember(meetingId, memberId);

        // 3. 이 회의에 있는 메시지인지 여부
        if (!messageRepository.existsByIdAndMeeting_Id(request.lastReadMessageId(), meetingId)) {
            throw new MessageNotFoundException();
        }

        // 4. 더 뒤의 메시지일 때만 읽음 위치 옮기기
        meetingMemberRepository.advanceLastReadMessageId(meetingId, memberId, request.lastReadMessageId());
    }
}
