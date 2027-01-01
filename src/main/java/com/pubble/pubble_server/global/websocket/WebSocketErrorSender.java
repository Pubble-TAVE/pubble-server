package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.response.ApiResponse.FieldErrorDetail;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.stereotype.Component;

import java.util.List;

// 연결 이후의 실패를 요청한 세션의 에러 경로(/user/queue/errors)로 보낸다. 연결은 유지한다
@Component
public class WebSocketErrorSender {

    private static final String ERROR_DESTINATION = "/queue/errors";

    private final SimpMessageSendingOperations messagingTemplate;

    // 전송 템플릿은 WebSocketConfig를 거쳐 만들어져, 바로 주입받으면 순환 참조가 생긴다
    public WebSocketErrorSender(@Lazy SimpMessageSendingOperations messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public void sendSubscribeError(String sessionId, String destination, ErrorCode errorCode) {
        send(sessionId, WebSocketErrorResponse.ofSubscribe(errorCode, destination));
    }

    public void sendMessageError(String sessionId, ErrorCode errorCode, String clientMessageId, List<FieldErrorDetail> errors) {
        send(sessionId, WebSocketErrorResponse.ofMessage(errorCode, clientMessageId, errors));
    }

    // 회원 ID로 보내면 세션을 찾지 못할 때 그 회원의 모든 탭으로 갈 수 있어, 받는 사람을 세션 ID로 지정한다
    private void send(String sessionId, WebSocketErrorResponse response) {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        accessor.setSessionId(sessionId);
        accessor.setLeaveMutable(true);
        messagingTemplate.convertAndSendToUser(sessionId, ERROR_DESTINATION, response, accessor.getMessageHeaders());
    }
}
