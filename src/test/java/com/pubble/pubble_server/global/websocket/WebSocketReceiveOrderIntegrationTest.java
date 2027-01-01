package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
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
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ExecutorChannelInterceptor;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

// 실제 서버에서 같은 연결의 요청을 받은 순서대로 처리하는지 검증
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=http://localhost:[*]")
@Import(TestcontainersConfiguration.class)
class WebSocketReceiveOrderIntegrationTest {

    @LocalServerPort
    private int port;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    @Qualifier("clientInboundChannel")
    private AbstractSubscribableChannel clientInboundChannel;

    // 첫 요청의 처리를 붙잡아 두고, 그동안 다음 요청이 시작되는지 본다. 순서를 지키면 시작되지 않아 1초를 다 기다린다
    @Test
    void 같은_연결의_요청은_앞_요청_처리가_끝난_뒤에_시작한다() throws Exception {
        List<String> steps = new CopyOnWriteArrayList<>();
        CountDownLatch secondStarted = new CountDownLatch(1);
        ExecutorChannelInterceptor recorder = new ExecutorChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                if ("second".equals(subscriptionId(message))) {
                    steps.add("second 시작");
                    secondStarted.countDown();
                }
                return message;
            }

            @Override
            public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
                if ("first".equals(subscriptionId(message))) {
                    awaitOneSecond(secondStarted);
                }
                return message;
            }

            @Override
            public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
                if ("first".equals(subscriptionId(message))) {
                    steps.add("first 완료");
                }
            }
        };
        clientInboundChannel.addInterceptor(recorder);
        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send(connectFrame(accessToken()));
            assertThat(client.receive()).startsWith("CONNECTED\n");

            client.send("UNSUBSCRIBE\nid:first\n\n\0UNSUBSCRIBE\nid:second\n\n\0");

            assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();
            // 요청 하나를 여러 핸들러가 나눠 처리하므로, 모든 핸들러의 처리가 먼저 끝나야 한다
            assertThat(steps).hasSizeGreaterThan(1).endsWith("second 시작");
        } finally {
            clientInboundChannel.removeInterceptor(recorder);
        }
    }

    private static String subscriptionId(Message<?> message) {
        return SimpMessageHeaderAccessor.getSubscriptionId(message.getHeaders());
    }

    private static void awaitOneSecond(CountDownLatch latch) {
        try {
            latch.await(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String accessToken() {
        Member member = memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이"));
        return jwtTokenProvider.createAccessToken(member.getId());
    }

    private static String connectFrame(String token) {
        return "CONNECT\naccept-version:1.2\nAuthorization:Bearer " + token + "\n\n\0";
    }
}
