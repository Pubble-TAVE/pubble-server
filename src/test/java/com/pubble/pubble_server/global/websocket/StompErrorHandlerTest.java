package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.exception.MemberNotFoundException;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.exception.InvalidStompRequestException;
import com.pubble.pubble_server.global.exception.InvalidTokenException;
import com.pubble.pubble_server.global.exception.TokenExpiredException;
import com.pubble.pubble_server.global.exception.UnauthorizedException;
import com.pubble.pubble_server.global.security.JwtProperties;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompConversionException;
import org.springframework.messaging.simp.stomp.StompDecoder;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.ImmutableMessageChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.messaging.StompSubProtocolHandler;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(OutputCaptureExtension.class)
class StompErrorHandlerTest {

    private static final String SECRET_TEXT = "Bearer secret-token-value";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final StompErrorHandler errorHandler = new StompErrorHandler(objectMapper);

    // 실제 Spring STOMP 처리기에 인터셉터와 에러 핸들러를 연결한 환경
    private final JwtTokenProvider jwtTokenProvider = new JwtTokenProvider(new JwtProperties(
            "pubble-jwt-test-secret-key-must-be-at-least-32-bytes", new JwtProperties.Expiration(60_000L, 120_000L)));
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final StompSubProtocolHandler protocolHandler = new StompSubProtocolHandler();
    private final ExecutorSubscribableChannel channel = new ExecutorSubscribableChannel();
    private final WebSocketSession session = mock(WebSocketSession.class);
    private final List<String> sentFrames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        protocolHandler.setErrorHandler(errorHandler);
        channel.addInterceptor(new StompAuthInterceptor(jwtTokenProvider, memberRepository));
        // 실제 서버에서는 Spring 설정이 자동으로 마지막에 붙인다. 없으면 헤더가 미리 잠겨 사용자를 등록할 수 없다
        channel.addInterceptor(new ImmutableMessageChannelInterceptor());
        given(session.getId()).willReturn("session-1");
        given(session.isOpen()).willReturn(true);
        given(session.getAttributes()).willReturn(new HashMap<>());
        willAnswer(invocation -> sentFrames.add(invocation.<WebSocketMessage<String>>getArgument(0).getPayload()))
                .given(session).sendMessage(any());
        given(memberRepository.findByIdAndDeletedAtIsNull(7L))
                .willReturn(Optional.of(Member.create("member@pubble.com", "encoded-password", "퍼블이")));
        protocolHandler.afterSessionStarted(session, channel);
    }

    static Stream<Arguments> 알려진_예외() {
        return Stream.of(
                Arguments.of(new UnauthorizedException(), 401, "UNAUTHORIZED", "인증 정보가 없습니다."),
                Arguments.of(new TokenExpiredException(), 401, "TOKEN_EXPIRED", "토큰이 만료되었습니다."),
                Arguments.of(new InvalidTokenException(), 401, "INVALID_TOKEN", "유효하지 않은 토큰입니다."),
                Arguments.of(new MemberNotFoundException(), 404, "MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다."),
                Arguments.of(new InvalidStompRequestException(), 400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.")
        );
    }

    @ParameterizedTest
    @MethodSource("알려진_예외")
    void 감싸진_예외에서_원인을_찾아_ERROR로_바꾼다(RuntimeException cause, int status, String code, String message) throws Exception {
        assertError(handle(connectMessage(), cause), status, code, message);
        assertError(handle(connectMessage(), new MessageDeliveryException(connectMessage(), "failed", cause)), status, code, message);
        assertError(handle(connectMessage(), new RuntimeException(new MessageDeliveryException(connectMessage(), "failed",
                new IllegalStateException(cause)))), status, code, message);
    }

    @Test
    void REST의_UNAUTHORIZED_문구는_바꾸지_않는다() {
        handle(connectMessage(), new UnauthorizedException());

        assertThat(new UnauthorizedException().getMessage()).isEqualTo("인증 정보가 유효하지 않습니다.");
    }

    @Test
    void 원본_메시지가_없는_STOMP_해석_오류는_INVALID_REQUEST() throws Exception {
        assertError(handle(null, new StompConversionException("Illegal header: '" + SECRET_TEXT + "'")),
                400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
        assertError(handle(null, new IllegalArgumentException("No enum constant " + SECRET_TEXT)),
                400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
    }

    static Stream<Arguments> 예상하지_못한_오류() {
        return Stream.of(
                Arguments.of(null, new IllegalStateException("No decoder " + SECRET_TEXT)),
                Arguments.of(null, new NullPointerException(SECRET_TEXT)),
                Arguments.of(connectMessage(), new RuntimeException(SECRET_TEXT)),
                Arguments.of(connectMessage(), new IllegalArgumentException(SECRET_TEXT)),
                Arguments.of(connectMessage(), new OutOfMemoryError(SECRET_TEXT)),
                Arguments.of(connectMessage(), new MessageDeliveryException(connectMessage(), SECRET_TEXT,
                        new IllegalStateException("select * from tb_member " + SECRET_TEXT)))
        );
    }

    @ParameterizedTest
    @MethodSource("예상하지_못한_오류")
    void 예상하지_못한_오류는_공통_문구만_보내고_원문을_남기지_않는다(Message<byte[]> clientMessage, Throwable error, CapturedOutput output)
            throws Exception {
        Message<byte[]> result = handle(clientMessage, error);

        assertError(result, 500, "INTERNAL_SERVER_ERROR", "서버 내부 오류가 발생했습니다.");
        assertThat(result.toString() + new String(result.getPayload(), StandardCharsets.UTF_8))
                .doesNotContain("secret-token-value", "tb_member", "java.lang");
        assertThat(output.getAll()).contains("INTERNAL_SERVER_ERROR").doesNotContain("secret-token-value", "tb_member", "Authorization");
    }

    @Test
    void 로그에는_에러_코드와_원인_종류만_남긴다(CapturedOutput output) {
        handle(connectMessage(), new MessageDeliveryException(connectMessage(), SECRET_TEXT, new InvalidTokenException()));
        handle(null, new StompConversionException("Illegal header: '" + SECRET_TEXT + "'"));

        assertThat(output.getAll())
                .contains("INVALID_TOKEN", "InvalidTokenException", "INVALID_REQUEST", "StompConversionException")
                .doesNotContain("secret-token-value", "Authorization", "Illegal header");
    }

    @Test
    @Timeout(5)
    void 원인이_서로를_가리켜도_끝난다() throws Exception {
        RuntimeException first = new RuntimeException("first");
        RuntimeException second = new RuntimeException("second", first);
        first.initCause(second);

        assertError(handle(connectMessage(), first), 500, "INTERNAL_SERVER_ERROR", "서버 내부 오류가 발생했습니다.");
    }

    @Test
    void JSON_변환에_실패하면_본문_없이_에러_코드만_보낸다(CapturedOutput output) throws Exception {
        ObjectMapper brokenMapper = mock(ObjectMapper.class);
        given(brokenMapper.writeValueAsBytes(any())).willThrow(new JsonProcessingException(SECRET_TEXT) {
        });

        Message<byte[]> result = new StompErrorHandler(brokenMapper).handleClientMessageProcessingError(connectMessage(), new InvalidTokenException());

        assertThat(StompHeaderAccessor.wrap(result).getMessage()).isEqualTo("INVALID_TOKEN");
        assertThat(result.getPayload()).isEmpty();
        assertThat(output.getAll()).doesNotContain("secret-token-value");
    }

    // heart-beat 시간 초과로 끊을 때 Spring이 만드는 ERROR
    @Test
    void 서버가_만든_연결_종료_ERROR는_Spring_기본값을_유지한다() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.ERROR);
        accessor.setMessage("Session closed.");

        Message<byte[]> result = errorHandler.handleErrorMessageToClient(MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders()));

        assertThat(StompHeaderAccessor.wrap(result).getMessage()).isEqualTo("Session closed.");
        assertThat(result.getPayload()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SEND\ndestination:/app/meetings/1/messages\n\n{}\0", "SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0",
            "UNSUBSCRIBE\nid:1\n\n\0", "DISCONNECT\n\n\0", "DISCONNECT\nreceipt:1\n\n\0", "ACK\nid:1\n\n\0", "\n"})
    void 연결_전에_온_요청은_종류와_관계없이_UNAUTHORIZED로_응답하고_끊는다(String frame) throws Exception {
        receive(frame);

        assertClosedWith(401, "UNAUTHORIZED", "인증 정보가 없습니다.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONNECT", "STOMP"})
    void 연결된_뒤_다시_연결하면_INVALID_REQUEST로_응답하고_끊는다(String command) throws Exception {
        receive(connectFrame("CONNECT"));
        verify(session, never()).close(any());

        receive(connectFrame(command));

        assertClosedWith(400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"HELLO\n\n\0", "SEND\nbad-header\n\n\0", "SUBSCRIBE\nid:1\n\nbody\0", "SEND\ndestination:/a\ncontent-type:bad\n\nx\0",
            "GET / HTTP/1.1\r\n\r\n"})
    void 깨진_요청은_연결_전후_모두_INVALID_REQUEST로_응답하고_끊는다(String frame) throws Exception {
        receive(frame);

        assertClosedWith(400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
    }

    @Test
    void 인증에_실패하면_ERROR를_한_번만_보내고_끊는다() throws Exception {
        receive("CONNECT\naccept-version:1.2\nAuthorization:Bearer not-a-jwt\n\n\0SEND\ndestination:/topic/meetings/1\n\n{}\0");

        assertClosedWith(401, "INVALID_TOKEN", "유효하지 않은 토큰입니다.");
    }

    @Test
    void 나눠서_도착한_정상_요청과_인증_후_heart_beat는_오류가_아니다() throws Exception {
        String frame = connectFrame("CONNECT");
        receive(frame.substring(0, 20));
        receive(frame.substring(20));
        receive("\n");
        receive("SEND\ndestination:/app/meetings/1/messages\n\n{}\0");

        assertThat(sentFrames).isEmpty();
        verify(session, never()).close(any());
    }

    private Message<byte[]> handle(Message<byte[]> clientMessage, Throwable error) {
        return errorHandler.handleClientMessageProcessingError(clientMessage, error);
    }

    private void receive(String frame) {
        protocolHandler.handleMessageFromClient(session, new TextMessage(frame), channel);
    }

    private String connectFrame(String command) {
        return command + "\naccept-version:1.2\nAuthorization:Bearer " + jwtTokenProvider.createAccessToken(7L) + "\n\n\0";
    }

    private void assertClosedWith(int status, String code, String message) throws Exception {
        assertThat(sentFrames).hasSize(1);
        assertError(decode(sentFrames.get(0)), status, code, message);
        InOrder inOrder = inOrder(session);
        inOrder.verify(session).sendMessage(any());
        inOrder.verify(session).close(CloseStatus.PROTOCOL_ERROR);
    }

    private void assertError(Message<byte[]> result, int status, String code, String message) throws Exception {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(result);
        assertThat(accessor.getCommand()).isEqualTo(StompCommand.ERROR);
        assertThat(accessor.getMessage()).isEqualTo(code);
        assertThat(accessor.getFirstNativeHeader("content-type")).isEqualTo("application/json");

        JsonNode body = objectMapper.readTree(new String(result.getPayload(), StandardCharsets.UTF_8));
        assertThat(body).isEqualTo(objectMapper.createObjectNode()
                .put("status", status).put("success", false).put("code", code).put("message", message));
    }

    private static Message<byte[]> connectMessage() {
        Message<byte[]> message = decode("CONNECT\naccept-version:1.2\nAuthorization:" + SECRET_TEXT + "\n\n\0");
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
        accessor.setSessionId("session-1");
        return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
    }

    private static Message<byte[]> decode(String frame) {
        return new StompDecoder().decode(ByteBuffer.wrap(frame.getBytes(StandardCharsets.UTF_8))).get(0);
    }
}
