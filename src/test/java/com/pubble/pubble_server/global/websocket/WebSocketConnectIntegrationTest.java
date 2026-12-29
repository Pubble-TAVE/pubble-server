package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.security.JwtProperties;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.StompTestClient;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

// 실제 서버·MySQL에서 /ws 연결부터 인증, 에러 응답, 종료까지 원문 프레임으로 검증
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=https://app.example, https://*.team.example, http://localhost:[*]")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class WebSocketConnectIntegrationTest {

    private static final int PROTOCOL_ERROR = 1002;

    @LocalServerPort
    private int port;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    @Qualifier("clientInboundChannel")
    private AbstractSubscribableChannel clientInboundChannel;
    @MockitoSpyBean
    private MemberRepository memberRepository;

    @Test
    void 만료_위조_리프레시_토큰은_각각의_에러로_거절한다(CapturedOutput output) throws Exception {
        Long memberId = saveMember().getId();
        String expired = provider(jwtProperties.secretKey(), -1_000L).createAccessToken(memberId);
        String forged = provider("another-jwt-test-secret-key-at-least-32-bytes", 60_000L).createAccessToken(memberId);
        String refresh = jwtTokenProvider.createRefreshToken(memberId);

        assertRejected(connectFrame(expired), 401, "TOKEN_EXPIRED", "토큰이 만료되었습니다.");
        assertRejected(connectFrame(forged), 401, "INVALID_TOKEN", "유효하지 않은 토큰입니다.");
        assertRejected(connectFrame(refresh), 401, "INVALID_TOKEN", "유효하지 않은 토큰입니다.");
        assertRejected(connectFrame("not-a-jwt"), 401, "INVALID_TOKEN", "유효하지 않은 토큰입니다.");

        // 실패해도 토큰이 출력되지 않도록 포함 여부만 비교한다
        for (String token : List.of(expired, forged, refresh)) {
            assertThat(output.getAll().contains(token)).as("로그에 토큰이 남음").isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Authorization:Bearer \n", "Authorization:Basic abc\n", "Authorization: Bearer abc\n"})
    void 인증_헤더가_없거나_형식이_다르면_UNAUTHORIZED(String header) throws Exception {
        assertRejected("CONNECT\naccept-version:1.2\n" + header + "\n\0", 401, "UNAUTHORIZED", "인증 정보가 없습니다.");
    }

    @Test
    void 없는_회원과_탈퇴한_회원은_MEMBER_NOT_FOUND() throws Exception {
        Member withdrawn = saveMember();
        withdrawn.withdraw(LocalDateTime.now());
        memberRepository.save(withdrawn);

        assertRejected(connectFrame(jwtTokenProvider.createAccessToken(Long.MAX_VALUE)), 404, "MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다.");
        assertRejected(connectFrame(jwtTokenProvider.createAccessToken(withdrawn.getId())), 404, "MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다.");
    }

    @Test
    void 회원_조회_중_DB_오류는_원문_없이_500(CapturedOutput output) throws Exception {
        doThrow(new DataAccessResourceFailureException("select * from tb_member"))
                .when(memberRepository).findByIdAndDeletedAtIsNull(any());

        assertRejected(connectFrame(jwtTokenProvider.createAccessToken(1L)), 500, "INTERNAL_SERVER_ERROR", "서버 내부 오류가 발생했습니다.");
        assertThat(output.getAll()).contains("INTERNAL_SERVER_ERROR").doesNotContain("select * from tb_member");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "accept-version:1.1,1.0\n"})
    void 버전_1_2가_없으면_기다리게_하지_않고_INVALID_REQUEST(String versionHeader) throws Exception {
        assertRejected("CONNECT\n" + versionHeader + "Authorization:Bearer " + accessToken() + "\n\n\0",
                400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
    }

    @Test
    void heart_beat_헤더가_없어도_연결된다() throws Exception {
        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send(connectFrame(accessToken()));

            assertThat(client.receive()).startsWith("CONNECTED\n").contains("\nheart-beat:10000,10000\n");
        }
    }

    // 요청 여러 개가 한 번에 와도 ERROR는 한 번만 보낸다
    @ParameterizedTest
    @ValueSource(strings = {"SEND\ndestination:/app/meetings/1/messages\n\n{}\0", "SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0",
            "DISCONNECT\nreceipt:1\n\n\0", "\n", "SEND\ndestination:/a\n\n{}\0SUBSCRIBE\nid:1\ndestination:/b\n\n\0DISCONNECT\n\n\0"})
    void 연결_전_요청은_종류와_개수에_관계없이_UNAUTHORIZED_한_번으로_끝난다(String frames) throws Exception {
        assertRejected(frames, 401, "UNAUTHORIZED", "인증 정보가 없습니다.");
    }

    @Test
    void HTTP_접속_요청의_토큰은_STOMP_인증을_대신하지_않는다() throws Exception {
        String authorization = "Bearer " + accessToken();

        try (StompTestClient client = StompTestClient.open(port, null, authorization)) {
            client.send("SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0");
            assertErrorAndClosed(client, 401, "UNAUTHORIZED", "인증 정보가 없습니다.");
        }
        try (StompTestClient client = StompTestClient.open(port, null, authorization)) {
            client.send("CONNECT\naccept-version:1.2\n\n\0");
            assertErrorAndClosed(client, 401, "UNAUTHORIZED", "인증 정보가 없습니다.");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONNECT", "STOMP"})
    void 연결된_뒤_다시_연결하면_INVALID_REQUEST로_끊는다(String command) throws Exception {
        try (StompTestClient client = connect()) {
            client.send(connectFrame(accessToken()).replaceFirst("CONNECT", command));

            assertErrorAndClosed(client, 400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"HELLO\n\n\0", "SEND\nbad-header\n\n\0"})
    void 깨진_요청은_연결_전후_모두_INVALID_REQUEST로_끊는다(String frame) throws Exception {
        assertRejected(frame, 400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
        try (StompTestClient client = connect()) {
            client.send(frame);
            assertErrorAndClosed(client, 400, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.");
        }
    }

    @Test
    void 나눠서_보낸_CONNECT도_정상_연결된다() throws Exception {
        String frame = connectFrame(accessToken());

        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send(frame.substring(0, 25));
            client.send(frame.substring(25));

            assertThat(client.receive()).startsWith("CONNECTED\n");
        }
    }

    // 마지막 DISCONNECT의 RECEIPT가 첫 응답이면, 그 전 요청에는 응답이 없었고 연결도 살아 있었다는 뜻이다
    @Test
    void 인증_후_구독과_전송은_응답_없이_버려지고_연결은_유지된다() throws Exception {
        List<SimpMessageType> passed = new CopyOnWriteArrayList<>();
        ChannelInterceptor recorder = new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                passed.add(SimpMessageHeaderAccessor.getMessageType(message.getHeaders()));
                return message;
            }
        };
        // 인증 인터셉터 뒤에 붙어, 브로커와 핸들러로 실제 넘어간 요청만 기록한다
        clientInboundChannel.addInterceptor(recorder);
        try (StompTestClient client = connect()) {
            for (String destination : List.of("/topic/meetings/1", "/queue/errors", "/user/queue/errors", "/app/meetings/1/messages", "/unknown")) {
                client.send("SUBSCRIBE\nid:" + destination + "\ndestination:" + destination + "\n\n\0");
                client.send("SEND\ndestination:" + destination + "\n\n{}\0");
            }
            client.send("DISCONNECT\nreceipt:last\n\n\0");

            assertThat(client.receive()).startsWith("RECEIPT\n").contains("receipt-id:last");
            assertThat(passed).contains(SimpMessageType.CONNECT, SimpMessageType.DISCONNECT)
                    .doesNotContain(SimpMessageType.SUBSCRIBE, SimpMessageType.MESSAGE);
        } finally {
            clientInboundChannel.removeInterceptor(recorder);
        }
    }

    @Test
    void 연결한_뒤_토큰이_만료돼도_끊지_않는다() throws Exception {
        String shortToken = provider(jwtProperties.secretKey(), 2_000L).createAccessToken(saveMember().getId());

        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send(connectFrame(shortToken));
            assertThat(client.receive()).startsWith("CONNECTED\n");
            while (jwtTokenProvider.validateToken(shortToken)) {
                Thread.sleep(100);
            }

            client.send("SEND\ndestination:/app/meetings/1/messages\n\n{}\0DISCONNECT\nreceipt:last\n\n\0");
            assertThat(client.receive()).startsWith("RECEIPT\n");
        }
    }

    @Test
    void 서버가_heart_beat를_보낸다() throws Exception {
        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send("CONNECT\naccept-version:1.2\nheart-beat:10000,10000\nAuthorization:Bearer " + accessToken() + "\n\n\0");
            assertThat(client.receive()).startsWith("CONNECTED\n");

            assertThat(client.receive()).isEqualTo("\n");
        }
    }

    @ParameterizedTest
    @CsvSource({"https://app.example, 101", "https://a.team.example, 101", "http://localhost:5173, 101",
            "http://app.example, 403", "https://app.example.evil.example, 403", "https://evilapp.example, 403",
            "https://evil-team.example, 403", "https://pubble.kr, 403"})
    void 쉼표로_설정한_여러_Origin만_접속할_수_있다(String origin, int expectedStatus) {
        assertThat(StompTestClient.handshakeStatus(port, origin)).isEqualTo(expectedStatus);
    }

    private void assertRejected(String frames, int status, String code, String message) throws Exception {
        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send(frames);
            assertErrorAndClosed(client, status, code, message);
        }
    }

    private void assertErrorAndClosed(StompTestClient client, int status, String code, String message) throws Exception {
        String error = client.receive();
        assertThat(error).startsWith("ERROR\n").endsWith("\0");
        int bodyStart = error.indexOf("\n\n") + 2;
        assertThat(error.substring(0, bodyStart).lines()).contains("message:" + code, "content-type:application/json");
        assertThat(objectMapper.readTree(error.substring(bodyStart, error.length() - 1))).isEqualTo(objectMapper.createObjectNode()
                .put("status", status).put("success", false).put("code", code).put("message", message));
        assertThat(client.awaitCloseCode()).isEqualTo(PROTOCOL_ERROR);
        assertThat(client.hasMoreFrames()).isFalse();
    }

    private StompTestClient connect() throws Exception {
        StompTestClient client = StompTestClient.open(port, null);
        client.send(connectFrame(accessToken()));
        assertThat(client.receive()).startsWith("CONNECTED\n");
        return client;
    }

    private String accessToken() {
        return jwtTokenProvider.createAccessToken(saveMember().getId());
    }

    private Member saveMember() {
        return memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이"));
    }

    private static String connectFrame(String token) {
        return "CONNECT\naccept-version:1.2\nAuthorization:Bearer " + token + "\n\n\0";
    }

    private static JwtTokenProvider provider(String secret, long accessExpiration) {
        return new JwtTokenProvider(new JwtProperties(secret, new JwtProperties.Expiration(accessExpiration, 120_000L)));
    }
}
