package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.domain.meeting.service.MeetingAccessValidator;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// 브로커에 등록된 구독을 추적하고, 회의에서 빠진 회원의 구독을 모든 탭에서 해제한다
// SimpUserRegistry는 거절된 구독도 등록된 것으로 기록하므로 쓰지 않는다
@Slf4j
@Component
public class MeetingSubscriptionManager implements ExecutorChannelInterceptor {

    private final MeetingAccessValidator meetingAccessValidator;
    private final WebSocketErrorSender webSocketErrorSender;
    private final MessageChannel brokerChannel;

    // 세션 ID → 구독 ID → 구독
    private final Map<String, Map<String, Subscription>> sessions = new ConcurrentHashMap<>();

    // brokerChannel은 WebSocketConfig를 거쳐 만들어져, 바로 주입받으면 순환 참조가 생긴다
    public MeetingSubscriptionManager(MeetingAccessValidator meetingAccessValidator, WebSocketErrorSender webSocketErrorSender,
                                      @Lazy @Qualifier("brokerChannel") MessageChannel brokerChannel) {
        this.meetingAccessValidator = meetingAccessValidator;
        this.webSocketErrorSender = webSocketErrorSender;
        this.brokerChannel = brokerChannel;
    }

    // 브로커가 처리를 끝낸 직후 호출된다. 같은 연결의 다음 요청은 이 메서드가 끝난 뒤 처리된다 (연결 종료는 예외)
    @Override
    public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
        SimpMessageType type = SimpMessageHeaderAccessor.getMessageType(message.getHeaders());
        String sessionId = SimpMessageHeaderAccessor.getSessionId(message.getHeaders());
        if (!(handler instanceof SimpleBrokerMessageHandler) || type == null || sessionId == null) {
            return;
        }
        String subscriptionId = SimpMessageHeaderAccessor.getSubscriptionId(message.getHeaders());
        switch (type) {
            case CONNECT -> sessions.putIfAbsent(sessionId, new ConcurrentHashMap<>());
            case SUBSCRIBE -> onSubscribed(message, sessionId, subscriptionId);
            case UNSUBSCRIBE -> forget(sessionId, subscriptionId);
            case DISCONNECT -> sessions.remove(sessionId);
            default -> {
            }
        }
    }

    // 회원의 모든 탭에서 해당 회의의 구독만 해제한다. 한 건이 실패해도 나머지는 계속 해제한다
    public void unsubscribe(Long meetingId, Long memberId) {
        Subscription target = new Subscription(meetingId, memberId);
        sessions.forEach((sessionId, subscriptions) -> subscriptions.forEach((subscriptionId, subscription) -> {
            if (subscription.equals(target)) {
                unsubscribe(sessionId, subscriptionId, subscription);
            }
        }));
    }

    // 등록 전 검사와 등록 사이에 멤버에서 빠질 수 있어 한 번 더 확인한다
    // 반드시 추적 → 재확인 순서여야 한다. 재확인 뒤에 커밋된 제거는 추적 목록을 보고 해제되기 때문이다
    private void onSubscribed(Message<?> message, String sessionId, String subscriptionId) {
        Map<String, Subscription> subscriptions = sessions.get(sessionId);
        Principal user = SimpMessageHeaderAccessor.getUser(message.getHeaders());
        if (subscriptions == null || subscriptionId == null || user == null) {
            return;
        }
        String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
        // 에러 경로는 회의가 없지만, 같은 구독 ID를 회의 구독으로 잘못 추적하지 않도록 함께 기록한다
        Long meetingId = StompSubscribeInterceptor.ERROR_DESTINATION.equals(destination)
                ? null : StompSubscribeInterceptor.parseMeetingId(destination);
        Subscription subscription = new Subscription(meetingId, Long.valueOf(user.getName()));
        // 브로커처럼 이미 쓰는 구독 ID의 두 번째 구독은 무시한다
        if (subscriptions.putIfAbsent(subscriptionId, subscription) != null || meetingId == null) {
            return;
        }

        ErrorCode errorCode = recheck(subscription);
        if (errorCode != null) {
            unsubscribe(sessionId, subscriptionId, subscription);
            webSocketErrorSender.sendSubscribeError(sessionId, destination, errorCode);
        }
    }

    // 계속 구독해도 되면 null. 확인하지 못하면 안전하게 구독을 해제한다
    private ErrorCode recheck(Subscription subscription) {
        try {
            meetingAccessValidator.validateMember(subscription.meetingId(), subscription.memberId());
            return null;
        } catch (BusinessException e) {
            log.info("구독 등록 후 거절: code={}", e.getErrorCode());
            return e.getErrorCode();
        } catch (Exception e) {
            log.error("구독 등록 후 재확인 실패: code={}, cause={}", ErrorCode.INTERNAL_SERVER_ERROR, e.getClass().getName());
            return ErrorCode.INTERNAL_SERVER_ERROR;
        }
    }

    // 멤버 제거는 이미 커밋됐으므로 해제에 실패해도 예외를 던지지 않는다. 다음 제거 때 다시 해제하도록 추적은 되돌린다
    private void unsubscribe(String sessionId, String subscriptionId, Subscription subscription) {
        forget(sessionId, subscriptionId);
        try {
            SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.UNSUBSCRIBE);
            accessor.setSessionId(sessionId);
            accessor.setSubscriptionId(subscriptionId);
            brokerChannel.send(MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders()));
        } catch (Exception e) {
            log.error("구독 해제 실패: meetingId={}, memberId={}, cause={}",
                    subscription.meetingId(), subscription.memberId(), e.getClass().getName());
            sessions.computeIfPresent(sessionId, (id, subscriptions) -> {
                subscriptions.putIfAbsent(subscriptionId, subscription);
                return subscriptions;
            });
        }
    }

    private void forget(String sessionId, String subscriptionId) {
        Map<String, Subscription> subscriptions = sessions.get(sessionId);
        if (subscriptions != null && subscriptionId != null) {
            subscriptions.remove(subscriptionId);
        }
    }

    private record Subscription(Long meetingId, Long memberId) {
    }
}
