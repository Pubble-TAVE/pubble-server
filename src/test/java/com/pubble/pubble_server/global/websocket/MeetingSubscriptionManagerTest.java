package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.domain.meeting.service.MeetingAccessValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// 추적 목록이 브로커의 실제 등록 상태와 같게 유지되는지 검증. 브로커로 보낸 해제 요청(세션:구독 ID)으로 확인한다
@ExtendWith(MockitoExtension.class)
class MeetingSubscriptionManagerTest {

    private static final Long MEETING_ID = 2L;
    private static final Long OTHER_MEETING_ID = 3L;
    private static final Long MEMBER_ID = 4L;
    private static final String SESSION = "s1";

    @Mock
    private MeetingAccessValidator meetingAccessValidator;
    @Mock
    private WebSocketErrorSender webSocketErrorSender;
    @Mock
    private SimpleBrokerMessageHandler broker;

    private final ExecutorSubscribableChannel brokerChannel = new ExecutorSubscribableChannel();
    private final List<String> unsubscribed = new ArrayList<>();
    private boolean brokerFails;

    private MeetingSubscriptionManager manager;

    @BeforeEach
    void setUp() {
        brokerChannel.subscribe(message -> {
            if (brokerFails) {
                throw new IllegalStateException("broker");
            }
            assertThat(SimpMessageHeaderAccessor.getMessageType(message.getHeaders())).isEqualTo(SimpMessageType.UNSUBSCRIBE);
            unsubscribed.add(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()) + ":"
                    + SimpMessageHeaderAccessor.getSubscriptionId(message.getHeaders()));
        });
        manager = new MeetingSubscriptionManager(meetingAccessValidator, webSocketErrorSender, brokerChannel);
        handled(SimpMessageType.CONNECT, SESSION, null, null);
    }

    @Test
    void 같은_탭에서_같은_회의를_두_번_구독했으면_둘_다_해제한다() {
        subscribe("a", MEETING_ID);
        subscribe("b", MEETING_ID);

        manager.unsubscribe(MEETING_ID, MEMBER_ID);

        assertThat(unsubscribed).containsExactlyInAnyOrder("s1:a", "s1:b");
    }

    // 브로커는 이미 쓰는 구독 ID의 두 번째 구독을 무시한다. 추적이 이를 따르지 않으면 엉뚱한 구독을 해제한다
    @Test
    void 이미_쓰는_구독_ID로_다시_구독하면_먼저_등록된_구독으로_본다() {
        subscribe("same", OTHER_MEETING_ID);
        subscribe("same", MEETING_ID);

        manager.unsubscribe(MEETING_ID, MEMBER_ID);
        assertThat(unsubscribed).isEmpty();

        manager.unsubscribe(OTHER_MEETING_ID, MEMBER_ID);
        assertThat(unsubscribed).containsExactly("s1:same");
    }

    @Test
    void 에러_경로와_같은_ID를_쓴_회의_구독_때문에_에러_경로가_해제되지_않는다() {
        handled(SimpMessageType.SUBSCRIBE, SESSION, "same", "/user/queue/errors");
        subscribe("same", MEETING_ID);

        manager.unsubscribe(MEETING_ID, MEMBER_ID);

        assertThat(unsubscribed).isEmpty();
    }

    @Test
    void 클라이언트가_구독을_해제하거나_연결이_끝나면_추적하지_않는다() {
        subscribe("a", MEETING_ID);
        handled(SimpMessageType.UNSUBSCRIBE, SESSION, "a", null);
        manager.unsubscribe(MEETING_ID, MEMBER_ID);

        subscribe("b", MEETING_ID);
        handled(SimpMessageType.DISCONNECT, SESSION, null, null);
        manager.unsubscribe(MEETING_ID, MEMBER_ID);

        assertThat(unsubscribed).isEmpty();
    }

    // 연결 종료는 처리 순서를 기다리지 않아, 대기 중이던 구독보다 먼저 처리될 수 있다
    @Test
    void 연결이_끝난_뒤에_처리된_구독은_추적하지_않는다() {
        handled(SimpMessageType.DISCONNECT, SESSION, null, null);
        subscribe("a", MEETING_ID);

        manager.unsubscribe(MEETING_ID, MEMBER_ID);

        assertThat(unsubscribed).isEmpty();
    }

    @Test
    void 해제에_실패한_구독은_다음_제거_때_다시_해제한다() {
        subscribe("a", MEETING_ID);
        brokerFails = true;
        manager.unsubscribe(MEETING_ID, MEMBER_ID);
        brokerFails = false;

        manager.unsubscribe(MEETING_ID, MEMBER_ID);
        manager.unsubscribe(MEETING_ID, MEMBER_ID);

        assertThat(unsubscribed).containsExactly("s1:a");
    }

    @Test
    void 브로커가_아닌_처리기와_구독_ID가_없는_요청은_무시한다() {
        MessageHandler otherHandler = message -> {
        };
        manager.afterMessageHandled(message(SimpMessageType.SUBSCRIBE, SESSION, "a", topic(MEETING_ID)), brokerChannel, otherHandler, null);
        subscribe(null, MEETING_ID);

        manager.unsubscribe(MEETING_ID, MEMBER_ID);

        assertThat(unsubscribed).isEmpty();
        verify(meetingAccessValidator, never()).validateMember(any(), any());
    }

    private void subscribe(String subscriptionId, Long meetingId) {
        handled(SimpMessageType.SUBSCRIBE, SESSION, subscriptionId, topic(meetingId));
    }

    private void handled(SimpMessageType type, String sessionId, String subscriptionId, String destination) {
        manager.afterMessageHandled(message(type, sessionId, subscriptionId, destination), brokerChannel, broker, null);
    }

    private static Message<byte[]> message(SimpMessageType type, String sessionId, String subscriptionId, String destination) {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(type);
        accessor.setSessionId(sessionId);
        accessor.setSubscriptionId(subscriptionId);
        accessor.setDestination(destination);
        accessor.setUser(new UsernamePasswordAuthenticationToken(MEMBER_ID.toString(), null));
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private static String topic(Long meetingId) {
        return "/topic/meetings/" + meetingId;
    }
}
