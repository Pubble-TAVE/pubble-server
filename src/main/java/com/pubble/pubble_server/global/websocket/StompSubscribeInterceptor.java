package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.domain.meeting.exception.MeetingNotFoundException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.meeting.service.MeetingAccessValidator;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.exception.InvalidDestinationException;
import com.pubble.pubble_server.global.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 구독 권한 검사 (SUBSCRIBE /topic/meetings/{meetingId}, /user/queue/errors). 인증 검사 뒤에 실행한다
@Slf4j
@Component
@RequiredArgsConstructor
public class StompSubscribeInterceptor implements ChannelInterceptor {

    private static final String ERROR_DESTINATION = "/user/queue/errors";
    private static final Pattern MEETING_DESTINATION = Pattern.compile("/topic/meetings/(\\d+)");

    private final MeetingRepository meetingRepository;
    private final MeetingAccessValidator meetingAccessValidator;
    private final WebSocketErrorSender webSocketErrorSender;

    // 거절할 때 예외를 던지지 않는다. 구독만 버리고 에러를 보내 연결을 유지한다
    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        if (SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) != SimpMessageType.SUBSCRIBE) {
            return message;
        }
        String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
        try {
            validate(SimpMessageHeaderAccessor.getUser(message.getHeaders()), destination);
            return message;
        } catch (BusinessException e) {
            log.info("구독 거절: code={}", e.getErrorCode());
            reject(message, destination, e.getErrorCode());
        } catch (Exception e) {
            // 예외 문구에는 SQL 등 내부 정보가 섞일 수 있어 원인 종류만 남긴다
            log.error("구독 처리 실패: code={}, cause={}", ErrorCode.INTERNAL_SERVER_ERROR, e.getClass().getName());
            reject(message, destination, ErrorCode.INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    // 사용자 → 경로 → 회의 존재 → 회의 멤버 순서로 확인한다. 종료된 회의도 채팅을 볼 수 있어 상태는 확인하지 않는다
    private void validate(Principal user, String destination) {
        if (user == null) {
            throw new UnauthorizedException();
        }
        if (ERROR_DESTINATION.equals(destination)) {
            return;
        }
        Long meetingId = parseMeetingId(destination);
        meetingRepository.findByIdAndDeletedAtIsNull(meetingId).orElseThrow(MeetingNotFoundException::new);
        meetingAccessValidator.validateMember(meetingId, Long.valueOf(user.getName()));
    }

    private Long parseMeetingId(String destination) {
        Matcher matcher = MEETING_DESTINATION.matcher(destination == null ? "" : destination);
        if (!matcher.matches()) {
            throw new InvalidDestinationException();
        }
        try {
            return Long.valueOf(matcher.group(1));
        } catch (NumberFormatException e) {
            // 숫자지만 Long 범위를 넘는 ID
            throw new InvalidDestinationException();
        }
    }

    private void reject(Message<?> message, String destination, ErrorCode errorCode) {
        webSocketErrorSender.sendSubscribeError(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()), destination, errorCode);
    }
}
