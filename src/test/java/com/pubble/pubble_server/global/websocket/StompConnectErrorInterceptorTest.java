package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.security.JwtProperties;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompDecoder;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.MessageHeaderAccessor;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class StompConnectErrorInterceptorTest {

    private static final String REJECTED_CONNECT = "CONNECT\naccept-version:1.2\nAuthorization:Bearer not-a-jwt\n\n\0";

    private final JwtTokenProvider jwtTokenProvider = new JwtTokenProvider(new JwtProperties(
            "pubble-jwt-test-secret-key-must-be-at-least-32-bytes", new JwtProperties.Expiration(60_000L, 120_000L)));
    private final MemberRepository memberRepository = mock(MemberRepository.class);

    // 연결 하나의 상태. Spring이 연결마다 넣어 주는 세션 속성을 흉내 낸다
    private final Map<String, Object> sessionAttributes = new HashMap<>();
    private final ExecutorSubscribableChannel inboundChannel = new ExecutorSubscribableChannel();
    private final ExecutorSubscribableChannel outboundChannel = new ExecutorSubscribableChannel();
    private final List<Message<?>> delivered = new ArrayList<>();
    private final List<Message<?>> sentToClient = new ArrayList<>();

    @BeforeEach
    void setUp() {
        inboundChannel.addInterceptor(new StompConnectErrorInterceptor(new StompAuthInterceptor(jwtTokenProvider, memberRepository),
                new StompErrorHandler(new ObjectMapper()), outboundChannel));
        inboundChannel.subscribe(delivered::add);
        outboundChannel.subscribe(sentToClient::add);
    }

    @Test
    void 거절된_CONNECT는_예외_없이_요청한_세션에_ERROR를_보낸다() {
        boolean sent = send(REJECTED_CONNECT);

        assertThat(sent).isFalse();
        assertThat(delivered).isEmpty();
        assertThat(sentToClient).hasSize(1);
        StompHeaderAccessor error = MessageHeaderAccessor.getAccessor(sentToClient.get(0), StompHeaderAccessor.class);
        assertThat(error.getCommand()).isEqualTo(StompCommand.ERROR);
        assertThat(error.getSessionId()).isEqualTo("session-1");
        assertThat(error.getMessage()).isEqualTo("INVALID_TOKEN");
    }

    @Test
    void 처리_중_Error가_나도_응답_없이_기다리게_하지_않는다() {
        given(memberRepository.findByIdAndDeletedAtIsNull(any())).willThrow(new StackOverflowError());

        send("CONNECT\naccept-version:1.2\nAuthorization:Bearer " + jwtTokenProvider.createAccessToken(7L) + "\n\n\0");

        assertThat(sentToClient).hasSize(1);
        assertThat(MessageHeaderAccessor.getAccessor(sentToClient.get(0), StompHeaderAccessor.class).getMessage())
                .isEqualTo("INTERNAL_SERVER_ERROR");
    }

    @Test
    void 거절된_연결의_남은_요청은_ERROR를_더_보내지_않고_버린다() {
        send(REJECTED_CONNECT);

        send("SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0");
        send("SEND\ndestination:/app/meetings/1/messages\n\n{}\0");

        assertThat(sentToClient).hasSize(1);
        assertThat(delivered).isEmpty();
    }

    // 연결이 닫힐 때 Spring이 보내는 DISCONNECT까지 막으면 브로커에 세션이 남는다
    @Test
    void 거절된_연결도_정리용_DISCONNECT는_전달한다() {
        send(REJECTED_CONNECT);

        assertThat(send("DISCONNECT\n\n\0")).isTrue();
        assertThat(delivered).hasSize(1);
    }

    private boolean send(String frame) {
        Message<byte[]> message = new StompDecoder().decode(ByteBuffer.wrap(frame.getBytes(StandardCharsets.UTF_8))).get(0);
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        accessor.setSessionId("session-1");
        accessor.setSessionAttributes(sessionAttributes);
        return inboundChannel.send(message);
    }
}
