package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.StompTestClient;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.annotation.support.SimpAnnotationMethodMessageHandler;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Controller;
import org.springframework.util.MimeTypeUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// 메시지 전송(WS-2)·읽음(WS-4) 처리 중 생긴 실패가 에러 경로(WS-5)로 가는지 검증
// 원하는 실패를 일으키려고 테스트 전용 컨트롤러를 쓴다. 허용된 SEND 경로가 아니라서 메시지를 Spring 메시지 처리기에 직접 넣는다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=http://localhost:[*]")
@Import({TestcontainersConfiguration.class, WebSocketMessageErrorIntegrationTest.FailingController.class})
@ExtendWith(OutputCaptureExtension.class)
class WebSocketMessageErrorIntegrationTest {

    private static final String SEND = "/app/test-meetings/2/messages";
    private static final String READ = "/app/test-meetings/2/read";

    // 실제 메시지 컨트롤러와 경로가 겹치지 않도록 test-meetings를 쓴다
    @Controller
    static class FailingController {

        private RuntimeException failure;

        @MessageMapping("/test-meetings/{meetingId}/messages")
        void send(@DestinationVariable Long meetingId, @Valid @Payload SendRequest request) {
            throw failure;
        }

        @MessageMapping("/test-meetings/{meetingId}/read")
        void read(@DestinationVariable Long meetingId, @Valid @Payload ReadRequest request) {
            throw failure;
        }

        @MessageMapping("/test-meetings/{meetingId}/error/messages")
        void error(@DestinationVariable Long meetingId) {
            throw new StackOverflowError();
        }
    }

    record SendRequest(@NotBlank(message = "ID 필수") String clientMessageId, @NotBlank(message = "내용 필수") String content,
                       Long replyToMessageId) {
    }

    record ReadRequest(@NotNull(message = "읽은 ID 필수") Long lastReadMessageId) {
    }

    @LocalServerPort
    private int port;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private FailingController controller;
    @Autowired
    private SimpAnnotationMethodMessageHandler messageHandler;
    @Autowired
    @Qualifier("clientInboundChannel")
    private AbstractSubscribableChannel clientInboundChannel;

    private volatile String lastConnectedSessionId;
    private final ChannelInterceptor sessionRecorder = new ChannelInterceptor() {
        @Override
        public Message<?> preSend(Message<?> message, MessageChannel channel) {
            if (SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) == SimpMessageType.CONNECT) {
                lastConnectedSessionId = SimpMessageHeaderAccessor.getSessionId(message.getHeaders());
            }
            return message;
        }
    };

    private Member member;
    private StompTestClient client;
    private String sessionId;

    @BeforeEach
    void setUp() throws Exception {
        clientInboundChannel.addInterceptor(sessionRecorder);
        member = memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이"));
        client = connectWithErrorQueue();
        sessionId = lastConnectedSessionId;
        controller.failure = businessException(ErrorCode.MEETING_ACCESS_DENIED);
    }

    @AfterEach
    void tearDown() {
        client.close();
        clientInboundChannel.removeInterceptor(sessionRecorder);
    }

    // 에러 코드를 하나씩 연결하지 않으므로, 나중에 추가되는 코드도 그대로 전달된다
    @ParameterizedTest
    @EnumSource(value = ErrorCode.class, names = {"MEETING_ACCESS_DENIED", "MEETING_NOT_FOUND", "MEETING_ALREADY_COMPLETED"})
    void 전송_중_비즈니스_예외는_에러_코드와_clientMessageId를_보낸다(ErrorCode errorCode) throws Exception {
        controller.failure = businessException(errorCode);

        handle(SEND, "{\"clientMessageId\":\"c1\",\"content\":\"안녕\"}");

        assertThat(receiveError()).isEqualTo(error(errorCode, errorCode.getMessage()).put("clientMessageId", "c1"));
    }

    @Test
    void 읽음_중_비즈니스_예외에는_구분_필드가_없다() throws Exception {
        handle(READ, "{\"lastReadMessageId\":1,\"clientMessageId\":\"c1\"}");

        assertThat(receiveError()).isEqualTo(error(ErrorCode.MEETING_ACCESS_DENIED, "해당 회의에 접근 권한이 없습니다."));
    }

    @Test
    void UNAUTHORIZED는_WebSocket_문구로_보낸다() throws Exception {
        controller.failure = businessException(ErrorCode.UNAUTHORIZED);

        handle(READ, "{\"lastReadMessageId\":1}");

        assertThat(receiveError()).isEqualTo(error(ErrorCode.UNAUTHORIZED, "인증 정보가 없습니다."));
    }

    @Test
    void 전송_입력값_오류는_필드별_사유와_clientMessageId를_보낸다() throws Exception {
        handle(SEND, "{\"clientMessageId\":\"c1\",\"content\":\" \"}");

        ObjectNode expected = invalidRequest().put("clientMessageId", "c1");
        expected.putArray("errors").addObject().put("field", "content").put("reason", "내용 필수");
        assertThat(receiveError()).isEqualTo(expected);
    }

    @Test
    void 읽음_입력값_오류는_필드별_사유만_보낸다() throws Exception {
        handle(READ, "{}");

        ObjectNode expected = invalidRequest();
        expected.putArray("errors").addObject().put("field", "lastReadMessageId").put("reason", "읽은 ID 필수");
        assertThat(receiveError()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"content\":\"안녕\"}", "{\"clientMessageId\":null,\"content\":\"안녕\"}"})
    void clientMessageId가_없어도_에러는_보낸다(String body) throws Exception {
        handle(SEND, body);

        ObjectNode expected = invalidRequest();
        expected.putArray("errors").addObject().put("field", "clientMessageId").put("reason", "ID 필수");
        assertThat(receiveError()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"clientMessageId\":\"c1\",", "not-json", "[1]", "\"c1\"", ""})
    void 읽을_수_없는_본문은_clientMessageId_없이_INVALID_REQUEST(String body) throws Exception {
        handle(SEND, body);

        assertThat(receiveError()).isEqualTo(invalidRequest());
    }

    @Test
    void 필드_타입이_다르면_INVALID_REQUEST와_clientMessageId를_보낸다() throws Exception {
        handle(SEND, "{\"clientMessageId\":\"c1\",\"content\":\"안녕\",\"replyToMessageId\":\"abc\"}");

        assertThat(receiveError()).isEqualTo(invalidRequest().put("clientMessageId", "c1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "9223372036854775808"})
    void 경로의_회의_ID를_변환할_수_없으면_INVALID_REQUEST(String meetingId) throws Exception {
        handle("/app/test-meetings/" + meetingId + "/messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕\"}");

        assertThat(receiveError()).isEqualTo(invalidRequest().put("clientMessageId", "c1"));
    }

    @Test
    void 예상_못_한_오류는_내부_정보_없이_500을_보낸다(CapturedOutput output) throws Exception {
        controller.failure = new IllegalStateException("select * from tb_message");

        handle(SEND, "{\"clientMessageId\":\"c1\",\"content\":\"비밀 내용\"}");

        assertThat(receiveError()).isEqualTo(error(ErrorCode.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.").put("clientMessageId", "c1"));
        assertThat(output.getAll()).contains("INTERNAL_SERVER_ERROR", "java.lang.IllegalStateException")
                .doesNotContain("select * from tb_message", "비밀 내용");
    }

    @Test
    void 처리_중_Error가_나도_500을_보낸다() throws Exception {
        handle("/app/test-meetings/2/error/messages", "{\"clientMessageId\":\"c1\"}");

        assertThat(receiveError()).isEqualTo(error(ErrorCode.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.").put("clientMessageId", "c1"));
    }

    @Test
    void 입력값_오류의_로그에_메시지_내용을_남기지_않는다(CapturedOutput output) throws Exception {
        handle(SEND, "{\"clientMessageId\":\"\",\"content\":\"비밀 내용\"}");
        receiveError();
        handle(SEND, "{\"content\":\"비밀 내용\"");
        receiveError();

        assertThat(output.getAll()).doesNotContain("비밀 내용");
    }

    @Test
    void 탭이_두_개면_에러는_보낸_탭에만_가고_연결은_유지된다() throws Exception {
        try (StompTestClient otherTab = connectWithErrorQueue()) {
            handle(SEND, "{\"clientMessageId\":\"c1\",\"content\":\"안녕\"}");
            assertThat(receiveError().get("clientMessageId").asText()).isEqualTo("c1");
            handle(SEND, "{\"clientMessageId\":\"c2\",\"content\":\"안녕\"}");
            assertThat(receiveError().get("clientMessageId").asText()).isEqualTo("c2");

            // 다른 탭의 첫 응답이 자기 구독 에러면, 그 전에 온 에러는 없었다
            otherTab.send("SUBSCRIBE\nid:2\ndestination:/await\n\n\0");
            assertThat(otherTab.receive()).contains("INVALID_DESTINATION");
        }
    }

    private void handle(String destination, String body) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
        accessor.setDestination(destination);
        accessor.setContentType(MimeTypeUtils.APPLICATION_JSON);
        accessor.setSessionId(sessionId);
        accessor.setSessionAttributes(new HashMap<>());
        messageHandler.handleMessage(MessageBuilder.createMessage(body.getBytes(StandardCharsets.UTF_8), accessor.getMessageHeaders()));
    }

    private JsonNode receiveError() throws Exception {
        String frame = client.receive();
        assertThat(frame).startsWith("MESSAGE\n").contains("\ndestination:/user/queue/errors\n").endsWith("\0");
        return objectMapper.readTree(frame.substring(frame.indexOf("\n\n") + 2, frame.length() - 1));
    }

    private ObjectNode invalidRequest() {
        return error(ErrorCode.INVALID_REQUEST, "요청 값이 올바르지 않습니다.");
    }

    private ObjectNode error(ErrorCode errorCode, String message) {
        return objectMapper.createObjectNode().put("status", errorCode.getStatus().value()).put("success", false)
                .put("code", errorCode.name()).put("message", message);
    }

    // 에러 경로 등록까지 끝나도록, 잘못된 구독의 에러를 받은 뒤 돌려준다
    private StompTestClient connectWithErrorQueue() throws Exception {
        StompTestClient connected = StompTestClient.open(port, null);
        connected.send("CONNECT\naccept-version:1.2\nAuthorization:Bearer " + jwtTokenProvider.createAccessToken(member.getId()) + "\n\n\0");
        assertThat(connected.receive()).startsWith("CONNECTED\n");
        connected.send("SUBSCRIBE\nid:0\ndestination:/user/queue/errors\n\n\0SUBSCRIBE\nid:1\ndestination:/await\n\n\0");
        assertThat(connected.receive()).contains("INVALID_DESTINATION");
        return connected;
    }

    private static BusinessException businessException(ErrorCode errorCode) {
        return new BusinessException(errorCode) {
        };
    }
}
