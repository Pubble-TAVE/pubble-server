package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.StompTestClient;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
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
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

// 실제 서버·MySQL에서 구독 검사(WS-3)와 에러 전송(WS-5)을 원문 프레임으로 검증
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=http://localhost:[*]")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class WebSocketSubscribeIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 14, 0, 0);

    @LocalServerPort
    private int port;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private MeetingMemberRepository meetingMemberRepository;
    @MockitoSpyBean
    private MeetingRepository meetingRepository;
    @Autowired
    private SimpMessagingTemplate messagingTemplate;
    @Autowired
    @Qualifier("clientInboundChannel")
    private AbstractSubscribableChannel clientInboundChannel;
    @Autowired
    @Qualifier("clientOutboundChannel")
    private AbstractSubscribableChannel clientOutboundChannel;

    // 서버가 클라이언트로 내보낸 메시지의 (브로커) 경로. 받는 세션마다 한 건씩 쌓인다
    private final List<String> sentDestinations = new CopyOnWriteArrayList<>();
    private final ChannelInterceptor outboundRecorder = new ChannelInterceptor() {
        @Override
        public Message<?> preSend(Message<?> message, MessageChannel channel) {
            String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
            if (destination != null) {
                sentDestinations.add(destination);
            }
            return message;
        }
    };

    private Member member;
    private Member outsider;
    private Meeting meeting;

    @BeforeEach
    void setUp() {
        member = saveMember();
        outsider = saveMember();
        meeting = saveMeeting(member);
        clientOutboundChannel.addInterceptor(outboundRecorder);
    }

    @AfterEach
    void tearDown() {
        clientOutboundChannel.removeInterceptor(outboundRecorder);
    }

    @Test
    void 회의_멤버는_구독한_회의의_메시지를_받는다() throws Exception {
        try (StompTestClient client = connectWithErrorQueue(member)) {
            subscribe(client, topic(meeting));
            awaitProcessed(client);

            assertThat(broadcast(meeting)).isEqualTo(1);
            assertThat(client.receive()).startsWith("MESSAGE\n").contains("destination:" + topic(meeting) + "\n").contains("{\"type\":\"TEST\"}");
        }
    }

    @Test
    void 종료된_회의도_구독할_수_있다() throws Exception {
        meeting.end(false, NOW);
        meetingRepository.save(meeting);

        try (StompTestClient client = connectWithErrorQueue(member)) {
            subscribe(client, topic(meeting));
            awaitProcessed(client);

            assertThat(broadcast(meeting)).isEqualTo(1);
            assertThat(client.receive()).contains("destination:" + topic(meeting) + "\n");
        }
    }

    @Test
    void 회의_멤버가_아니면_에러만_받고_회의_메시지는_받지_못한다() throws Exception {
        try (StompTestClient client = connectWithErrorQueue(outsider)) {
            subscribe(client, topic(meeting));

            assertError(client, 403, "MEETING_ACCESS_DENIED", "해당 회의에 접근 권한이 없습니다.", topic(meeting));
            assertThat(broadcast(meeting)).isZero();
        }
    }

    @Test
    void 없거나_삭제된_회의는_MEETING_NOT_FOUND() throws Exception {
        meeting.delete(NOW);
        meetingRepository.save(meeting);

        try (StompTestClient client = connectWithErrorQueue(member)) {
            subscribe(client, topic(meeting));
            assertError(client, 404, "MEETING_NOT_FOUND", "회의를 찾을 수 없습니다.", topic(meeting));

            subscribe(client, "/topic/meetings/" + Long.MAX_VALUE);
            assertError(client, 404, "MEETING_NOT_FOUND", "회의를 찾을 수 없습니다.", "/topic/meetings/" + Long.MAX_VALUE);
            assertThat(broadcast(meeting)).isZero();
        }
    }

    // 와일드카드를 통과시키면 브로커가 모든 회의의 메시지를 보낸다
    @ParameterizedTest
    @ValueSource(strings = {"/topic/**", "/topic/meetings/*", "/topic/meetings/abc", "/topic/meetings/9223372036854775808",
            "/queue/**", "/queue/errors-userother", "/user/7/queue/errors", "/app/meetings/1/messages", "/unknown"})
    void 허용하지_않은_경로는_INVALID_DESTINATION이고_아무_메시지도_받지_못한다(String destination) throws Exception {
        try (StompTestClient client = connectWithErrorQueue(member)) {
            subscribe(client, destination);

            assertError(client, 400, "INVALID_DESTINATION", "잘못된 구독 경로입니다.", destination);
            assertThat(broadcast(meeting)).isZero();
        }
    }

    // 에러 경로 등록이 끝나기 전에 다음 구독을 검사하면 에러가 사라진다. 등록을 일부러 늦춰, 순서를 지키는지 확인한다
    @Test
    void 에러_경로_등록이_늦어져도_이어서_보낸_구독의_에러를_받는다() throws Exception {
        ExecutorChannelInterceptor slowRegistration = new ExecutorChannelInterceptor() {
            @Override
            public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
                if ("/user/queue/errors".equals(SimpMessageHeaderAccessor.getDestination(message.getHeaders()))) {
                    sleep(500);
                }
                return message;
            }
        };
        clientInboundChannel.addInterceptor(slowRegistration);
        try (StompTestClient client = connect(outsider)) {
            client.send(subscribeFrame("/user/queue/errors") + subscribeFrame(topic(meeting)));

            assertError(client, 403, "MEETING_ACCESS_DENIED", "해당 회의에 접근 권한이 없습니다.", topic(meeting));
        } finally {
            clientInboundChannel.removeInterceptor(slowRegistration);
        }
    }

    @Test
    void 구독에_실패한_뒤에도_같은_연결로_다른_회의를_구독할_수_있다() throws Exception {
        Meeting other = saveMeeting(outsider);

        try (StompTestClient client = connectWithErrorQueue(outsider)) {
            subscribe(client, topic(meeting));
            assertError(client, 403, "MEETING_ACCESS_DENIED", "해당 회의에 접근 권한이 없습니다.", topic(meeting));

            subscribe(client, topic(other));
            awaitProcessed(client);

            assertThat(broadcast(other)).isEqualTo(1);
            assertThat(client.receive()).contains("destination:" + topic(other) + "\n");
        }
    }

    @Test
    void 탭이_두_개면_에러는_요청한_탭에만_간다() throws Exception {
        try (StompTestClient requested = connectWithErrorQueue(outsider); StompTestClient otherTab = connectWithErrorQueue(outsider)) {
            awaitProcessed(otherTab);
            sentDestinations.clear();

            subscribe(requested, topic(meeting));

            assertError(requested, 403, "MEETING_ACCESS_DENIED", "해당 회의에 접근 권한이 없습니다.", topic(meeting));
            assertThat(sentDestinations).hasSize(1);
            assertThat(otherTab.hasMoreFrames()).isFalse();
        }
    }

    @Test
    void 조회_중_DB_오류는_원문_없이_500을_보내고_연결을_유지한다(CapturedOutput output) throws Exception {
        doThrow(new DataAccessResourceFailureException("select * from tb_meeting"))
                .when(meetingRepository).findByIdAndDeletedAtIsNull(meeting.getId());

        try (StompTestClient client = connectWithErrorQueue(member)) {
            subscribe(client, topic(meeting));
            assertError(client, 500, "INTERNAL_SERVER_ERROR", "서버 내부 오류가 발생했습니다.", topic(meeting));

            reset(meetingRepository);
            subscribe(client, topic(meeting));
            awaitProcessed(client);
            assertThat(broadcast(meeting)).isEqualTo(1);
        }
        assertThat(output.getAll()).contains("INTERNAL_SERVER_ERROR").doesNotContain("select * from tb_meeting");
    }

    // 회의 경로로 메시지를 보내고, 실제로 받는 연결 수를 돌려준다. 브로커는 호출한 스레드에서 바로 나눠 보낸다
    private long broadcast(Meeting target) {
        sentDestinations.clear();
        messagingTemplate.convertAndSend(topic(target), Map.of("type", "TEST"));
        return sentDestinations.stream().filter(topic(target)::equals).count();
    }

    // 성공한 구독은 응답이 없다. 뒤이어 잘못된 구독을 보내고 그 에러를 받으면, 앞 요청까지 처리가 끝난 것이다
    private void awaitProcessed(StompTestClient client) throws Exception {
        subscribe(client, "/await");
        assertError(client, 400, "INVALID_DESTINATION", "잘못된 구독 경로입니다.", "/await");
    }

    private void assertError(StompTestClient client, int status, String code, String message, String destination) throws Exception {
        String frame = client.receive();
        assertThat(frame).startsWith("MESSAGE\n").contains("\ndestination:/user/queue/errors\n").endsWith("\0");
        JsonNode body = objectMapper.readTree(frame.substring(frame.indexOf("\n\n") + 2, frame.length() - 1));
        assertThat(body).isEqualTo(objectMapper.createObjectNode().put("status", status).put("success", false)
                .put("code", code).put("message", message).put("destination", destination));
    }

    private StompTestClient connectWithErrorQueue(Member user) throws Exception {
        StompTestClient client = connect(user);
        subscribe(client, "/user/queue/errors");
        return client;
    }

    private StompTestClient connect(Member user) throws Exception {
        StompTestClient client = StompTestClient.open(port, null);
        client.send("CONNECT\naccept-version:1.2\nAuthorization:Bearer " + jwtTokenProvider.createAccessToken(user.getId()) + "\n\n\0");
        assertThat(client.receive()).startsWith("CONNECTED\n");
        return client;
    }

    private static void subscribe(StompTestClient client, String destination) {
        client.send(subscribeFrame(destination));
    }

    private static String subscribeFrame(String destination) {
        return "SUBSCRIBE\nid:" + UUID.randomUUID() + "\ndestination:" + destination + "\n\n\0";
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String topic(Meeting meeting) {
        return "/topic/meetings/" + meeting.getId();
    }

    private Member saveMember() {
        return memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이"));
    }

    private Meeting saveMeeting(Member host) {
        Project project = projectRepository.save(Project.create("프로젝트", NOW));
        Meeting saved = meetingRepository.save(Meeting.start(project, "회의", NOW));
        meetingMemberRepository.save(MeetingMember.host(saved, host, NOW));
        return saved;
    }
}
