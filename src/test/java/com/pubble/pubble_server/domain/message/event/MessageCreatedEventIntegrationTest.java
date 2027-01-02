package com.pubble.pubble_server.domain.message.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.global.config.WebSocketConfig;
import com.pubble.pubble_server.global.websocket.MeetingSubscriptionManager;
import com.pubble.pubble_server.global.websocket.MeetingWebSocketEventPublisher;
import com.pubble.pubble_server.global.websocket.StompConnectErrorInterceptor;
import com.pubble.pubble_server.global.websocket.StompErrorHandler;
import com.pubble.pubble_server.global.websocket.StompSubscribeInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.SubscribableChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringJUnitWebConfig(classes = {
        WebSocketConfig.class, MeetingWebSocketEventPublisher.class, MessageCreatedEventListener.class,
        MessageCreatedEventIntegrationTest.TestConfig.class
})
@TestPropertySource(properties = "websocket.allowed-origins=https://api.pubble.my")
class MessageCreatedEventIntegrationTest {

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    @Qualifier("brokerChannel")
    private SubscribableChannel brokerChannel;

    private final List<Message<?>> messages = new ArrayList<>();
    private final MessageHandler capture = messages::add;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void subscribeToBrokerChannel() {
        brokerChannel.subscribe(capture);
    }

    @AfterEach
    void unsubscribeFromBrokerChannel() {
        brokerChannel.unsubscribe(capture);
    }

    @Test
    void 저장_커밋_후_해당_회의_토픽에_채팅_이벤트를_한_번_보낸다() throws Exception {
        transactions.executeWithoutResult(status -> {
            events.publishEvent(messageCreated(5L, "temp-1", 18L));
            assertThat(messages).isEmpty();
        });

        assertThat(messages).hasSize(1);
        Message<?> message = messages.get(0);
        assertThat(SimpMessageHeaderAccessor.getDestination(message.getHeaders()))
                .isEqualTo("/topic/meetings/2");

        JsonNode body = objectMapper.readTree((byte[]) message.getPayload());
        assertThat(body.path("type").asText()).isEqualTo("MESSAGE_CREATED");
        assertThat(body.path("meetingId").asLong()).isEqualTo(2);
        assertThat(body.path("agendaId").asLong()).isEqualTo(5);
        assertThat(body.path("sentAt").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00");

        JsonNode payload = body.path("payload");
        assertThat(payload.path("clientMessageId").asText()).isEqualTo("temp-1");
        JsonNode savedMessage = payload.path("message");
        assertThat(savedMessage.path("messageId").asLong()).isEqualTo(19);
        assertThat(savedMessage.path("senderType").asText()).isEqualTo("MEMBER");
        assertThat(savedMessage.path("senderMemberId").asLong()).isEqualTo(7);
        assertThat(savedMessage.path("messageType").asText()).isEqualTo("TEXT");
        assertThat(savedMessage.path("content").asText()).isEqualTo("안녕하세요");
        assertThat(savedMessage.path("replyToMessageId").asLong()).isEqualTo(18);
        assertThat(savedMessage.path("createdAt").asText()).isEqualTo("2026-12-29T14:21:30+09:00");
    }

    @Test
    void 공통_안건_ID는_null을_유지하고_없는_임시_ID와_답장_ID는_생략한다() throws Exception {
        transactions.executeWithoutResult(status -> events.publishEvent(messageCreated(null, null, null)));

        assertThat(messages).hasSize(1);
        JsonNode body = objectMapper.readTree((byte[]) messages.get(0).getPayload());
        assertThat(body.path("agendaId").isNull()).isTrue();
        assertThat(body.path("payload").has("clientMessageId")).isFalse();
        assertThat(body.path("payload").path("message").has("replyToMessageId")).isFalse();
    }

    @Test
    void 저장이_롤백되면_이벤트를_보내지_않는다() {
        transactions.executeWithoutResult(status -> {
            events.publishEvent(messageCreated(5L, "temp-1", null));
            status.setRollbackOnly();
        });

        assertThat(messages).isEmpty();
    }

    @Test
    void 트랜잭션_밖에서_등록한_이벤트는_보내지_않는다() {
        events.publishEvent(messageCreated(5L, "temp-1", null));

        assertThat(messages).isEmpty();
    }

    private MessageCreatedEvent messageCreated(Long agendaId, String clientMessageId, Long replyToMessageId) {
        var message = new MessageCreatedEvent.MessageSnapshot(
                19, "MEMBER", 7L, "TEXT", "안녕하세요", replyToMessageId,
                OffsetDateTime.parse("2026-12-29T14:21:30+09:00")
        );
        return new MessageCreatedEvent(2, agendaId, message, clientMessageId);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class TestConfig {

        @Bean
        DataSourceTransactionManager transactionManager() throws SQLException {
            DataSource dataSource = mock(DataSource.class);
            when(dataSource.getConnection()).thenAnswer(invocation -> mock(Connection.class));
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        TransactionTemplate transactionTemplate(DataSourceTransactionManager transactionManager) {
            return new TransactionTemplate(transactionManager);
        }

        @Bean
        StompConnectErrorInterceptor stompConnectErrorInterceptor() {
            return mock(StompConnectErrorInterceptor.class);
        }

        @Bean
        StompSubscribeInterceptor stompSubscribeInterceptor() {
            return mock(StompSubscribeInterceptor.class);
        }

        @Bean
        MeetingSubscriptionManager meetingSubscriptionManager() {
            return mock(MeetingSubscriptionManager.class);
        }

        @Bean
        StompErrorHandler stompErrorHandler() {
            return mock(StompErrorHandler.class);
        }
    }
}
