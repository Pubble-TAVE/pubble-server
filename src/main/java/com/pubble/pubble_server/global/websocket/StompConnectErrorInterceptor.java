package com.pubble.pubble_server.global.websocket;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

import java.util.Map;

// STOMP 인증에서 거절된 요청에 ERROR 프레임을 보낸다. 전송 후 연결은 Spring이 끊는다
// 수신 순서 보장을 켜면 인터셉터의 예외를 Spring이 삼켜 응답도 종료도 없으므로, 예외를 여기서 받아 직접 보낸다
@Component
public class StompConnectErrorInterceptor implements ChannelInterceptor {

    private static final String REJECTED_ATTRIBUTE = StompConnectErrorInterceptor.class.getName() + ".REJECTED";

    private final StompAuthInterceptor stompAuthInterceptor;
    private final StompErrorHandler stompErrorHandler;
    private final MessageChannel clientOutboundChannel;

    // 전송 채널은 WebSocketConfig를 거쳐 만들어져, 바로 주입받으면 순환 참조가 생긴다
    public StompConnectErrorInterceptor(StompAuthInterceptor stompAuthInterceptor, StompErrorHandler stompErrorHandler,
                                        @Lazy @Qualifier("clientOutboundChannel") MessageChannel clientOutboundChannel) {
        this.stompAuthInterceptor = stompAuthInterceptor;
        this.stompErrorHandler = stompErrorHandler;
        this.clientOutboundChannel = clientOutboundChannel;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        Map<String, Object> sessionAttributes = SimpMessageHeaderAccessor.getSessionAttributes(message.getHeaders());
        // 거절된 연결이 끊기기 전에 온 나머지 요청은 버린다. DISCONNECT는 Spring의 연결 정리에 필요해 통과시킨다
        if (sessionAttributes.containsKey(REJECTED_ATTRIBUTE)
                && SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) != SimpMessageType.DISCONNECT) {
            return null;
        }
        try {
            return stompAuthInterceptor.preSend(message, channel);
        } catch (Throwable e) {
            // Error도 놓치면 클라이언트가 응답 없이 기다리므로 모두 받는다
            sessionAttributes.put(REJECTED_ATTRIBUTE, true);
            sendError(message, e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private void sendError(Message<?> message, Throwable cause) {
        Message<byte[]> error = stompErrorHandler.handleClientMessageProcessingError((Message<byte[]>) message, cause);
        MessageHeaderAccessor.getAccessor(error, StompHeaderAccessor.class)
                .setSessionId(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()));
        clientOutboundChannel.send(error);
    }
}
