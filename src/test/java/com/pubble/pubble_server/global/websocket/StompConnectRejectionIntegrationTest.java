package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.support.StompTestClient;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.messaging.SubProtocolWebSocketHandler;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

// 실제 서버에서 연결이 거절된 뒤 남은 요청과 세션 정보가 정리되는지 검증
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=http://localhost:[*]")
@Import(TestcontainersConfiguration.class)
class StompConnectRejectionIntegrationTest {

    private static final int PROTOCOL_ERROR = 1002;

    @LocalServerPort
    private int port;
    @Autowired
    @Qualifier("clientInboundChannel")
    private AbstractSubscribableChannel clientInboundChannel;
    @Autowired
    @Qualifier("subProtocolWebSocketHandler")
    private WebSocketHandler webSocketHandler;

    @Test
    void 거절된_CONNECT와_함께_온_요청이_있어도_ERROR는_한_번이고_세션_정보가_남지_않는다() throws Exception {
        Set<String> sessionIds = ConcurrentHashMap.newKeySet();
        ChannelInterceptor recorder = new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                sessionIds.add(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()));
                return message;
            }
        };
        // 거절된 요청도 기록하도록 인증보다 앞에 붙인다
        clientInboundChannel.addInterceptor(0, recorder);
        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send("CONNECT\naccept-version:1.2\nAuthorization:Bearer not-a-jwt\n\n\0"
                    + "SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0SEND\ndestination:/app/meetings/1/messages\n\n{}\0");

            assertThat(client.receive()).startsWith("ERROR\n").contains("message:INVALID_TOKEN");
            assertThat(client.awaitCloseCode()).isEqualTo(PROTOCOL_ERROR);
            assertThat(client.hasMoreFrames()).isFalse();
        } finally {
            clientInboundChannel.removeInterceptor(recorder);
        }

        assertThat(sessionIds).hasSize(1);
        SubProtocolWebSocketHandler handler = (SubProtocolWebSocketHandler) webSocketHandler;
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(sessionsOf(handler)).doesNotContainKeys(sessionIds.toArray());
            assertThat(sessionsOf(handler.getProtocolHandlers().get(0))).doesNotContainKeys(sessionIds.toArray());
        });
    }

    // Spring이 연결 상태를 밖으로 공개하지 않아 내부 목록을 직접 확인한다
    @SuppressWarnings("unchecked")
    private static Map<Object, Object> sessionsOf(Object handler) {
        return (Map<Object, Object>) ReflectionTestUtils.getField(handler, "sessions");
    }
}
