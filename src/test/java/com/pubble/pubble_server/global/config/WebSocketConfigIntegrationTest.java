package com.pubble.pubble_server.global.config;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.StompTestClient;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// 실제 서버에서 /ws 접속 허용 범위와 STOMP 연결 설정을 검증
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class WebSocketConfigIntegrationTest {

    @LocalServerPort
    private int port;
    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private MemberRepository memberRepository;

    @ParameterizedTest
    @ValueSource(strings = {"CONNECT", "STOMP"})
    void 정상_토큰이면_CONNECTED를_받는다(String command) throws Exception {
        Long memberId = memberRepository.save(
                Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이")).getId();

        try (StompTestClient client = StompTestClient.open(port, "http://localhost:3000")) {
            client.send(command + "\naccept-version:1.2,1.1,1.0\nheart-beat:10000,10000\nAuthorization:Bearer "
                    + jwtTokenProvider.createAccessToken(memberId) + "\n\n\0");

            String connected = client.receive();
            assertThat(connected).startsWith("CONNECTED\n").endsWith("\n\n\0");
            assertThat(connected.lines()).contains("version:1.2", "heart-beat:10000,10000", "user-name:" + memberId);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://pubble.kr", "http://localhost", "http://localhost:3000", "http://localhost:5173"})
    void 기본_허용_Origin은_접속할_수_있다(String origin) {
        assertThat(StompTestClient.handshakeStatus(port, origin)).isEqualTo(101);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.example", "http://localhost.evil.example", "https://localhost:3000", "null",
            "http://pubble.kr", "https://pubble.kr.evil.example", "https://evil-pubble.kr"})
    void 허용하지_않은_Origin은_403(String origin) {
        assertThat(StompTestClient.handshakeStatus(port, origin)).isEqualTo(403);
    }

    @Test
    void Origin이_없어도_접속만_되고_토큰_인증은_똑같이_적용된다() throws Exception {
        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send("CONNECT\naccept-version:1.2\n\n\0");

            assertThat(client.receive()).startsWith("ERROR\n").contains("message:UNAUTHORIZED", "인증 정보가 없습니다.");
            assertThat(client.awaitCloseCode()).isEqualTo(1002);
        }
    }

    // 콜론이 빠진 헤더는 Spring이 원문을 예외 문구에 담는다
    @Test
    void 깨진_요청의_토큰과_헤더_원문은_로그에_남지_않는다(CapturedOutput output) throws Exception {
        try (StompTestClient client = StompTestClient.open(port, null)) {
            client.send("CONNECT\naccept-version:1.2\nAuthorization Bearer leaked-token-value\n\n\0");

            assertThat(client.receive()).contains("message:INVALID_REQUEST").doesNotContain("leaked-token-value");
            assertThat(client.awaitCloseCode()).isEqualTo(1002);
        }
        assertThat(output.getAll()).contains("INVALID_REQUEST").doesNotContain("leaked-token-value", "Authorization");
    }

    @ParameterizedTest
    @CsvSource({"POST, /ws", "GET, /ws/info", "GET, /ws/", "GET, /api/projects"})
    void GET_ws_외의_경로는_계속_인증이_필요하다(String method, String path) {
        ResponseEntity<String> response = restTemplate.exchange(path, HttpMethod.valueOf(method), null, String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getBody()).contains("\"code\":\"UNAUTHORIZED\"", "인증 정보가 유효하지 않습니다.");
    }
}
