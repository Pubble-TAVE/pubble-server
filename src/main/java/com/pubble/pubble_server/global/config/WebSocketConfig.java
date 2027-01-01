package com.pubble.pubble_server.global.config;

import com.pubble.pubble_server.global.websocket.MeetingSubscriptionManager;
import com.pubble.pubble_server.global.websocket.StompConnectErrorInterceptor;
import com.pubble.pubble_server.global.websocket.StompErrorHandler;
import com.pubble.pubble_server.global.websocket.StompSubscribeInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.util.Arrays;

// STOMP WebSocket 설정: 접속 경로(/ws)와 허용 Origin, 메시지 경로, heart-beat, 인증·에러 처리 연결
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final long HEARTBEAT_MILLIS = 10_000;
    // 허용 형식: 정확한 주소(https://a.kr), 특정 도메인의 하위 주소(https://*.a.kr), 포트만 자유로운 주소(http://localhost:[*])
    private static final String ORIGIN_FORMAT = "https?://(\\*(\\.[\\w-]+){2,}|[\\w-]+(\\.[\\w-]+)*)(:(\\d+|\\[\\*]))?";

    private final StompConnectErrorInterceptor stompConnectErrorInterceptor;
    private final StompSubscribeInterceptor stompSubscribeInterceptor;
    private final MeetingSubscriptionManager meetingSubscriptionManager;
    private final StompErrorHandler stompErrorHandler;
    private final String[] allowedOrigins;

    public WebSocketConfig(StompConnectErrorInterceptor stompConnectErrorInterceptor,
                           StompSubscribeInterceptor stompSubscribeInterceptor,
                           MeetingSubscriptionManager meetingSubscriptionManager, StompErrorHandler stompErrorHandler,
                           @Value("${websocket.allowed-origins}") String allowedOrigins) {
        this.stompConnectErrorInterceptor = stompConnectErrorInterceptor;
        this.stompSubscribeInterceptor = stompSubscribeInterceptor;
        this.meetingSubscriptionManager = meetingSubscriptionManager;
        this.stompErrorHandler = stompErrorHandler;
        this.allowedOrigins = StringUtils.tokenizeToStringArray(allowedOrigins, ",");
        // 와일드카드를 넓게 쓰면 모르는 사이트까지 허용되므로, 정한 형식이 아니면 서버를 시작하지 않는다
        if (!Arrays.stream(this.allowedOrigins).allMatch(origin -> origin.matches(ORIGIN_FORMAT))) {
            throw new IllegalStateException("WEBSOCKET_ALLOWED_ORIGINS 형식이 올바르지 않습니다. "
                    + "https://a.kr, https://*.a.kr, http://localhost:[*] 형식만 쓸 수 있습니다: " + allowedOrigins);
        }
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns(allowedOrigins);
        registry.setErrorHandler(stompErrorHandler);
        // 에러 경로 구독이 등록된 뒤 다음 구독을 처리하도록, 같은 연결의 요청은 받은 순서대로 하나씩 처리한다
        registry.setPreserveReceiveOrder(true);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
        registry.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[]{HEARTBEAT_MILLIS, HEARTBEAT_MILLIS})
                .setTaskScheduler(webSocketHeartbeatScheduler());
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompConnectErrorInterceptor, stompSubscribeInterceptor, meetingSubscriptionManager);
    }

    // Spring이 만드는 스케줄러를 주입받으면 이 설정과 순환 참조가 생겨 따로 둔다
    @Bean
    public ThreadPoolTaskScheduler webSocketHeartbeatScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        return scheduler;
    }
}
