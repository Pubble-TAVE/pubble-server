package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.meeting.service.MeetingAccessValidator;
import com.pubble.pubble_server.domain.meeting.service.MeetingMemberService;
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
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.AbstractSubscribableChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.ExecutorChannelInterceptor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

// 회의에서 빠진 회원의 구독 해제를 실제 서버·MySQL에서 검증. 동시성은 정해진 지점에서 멤버를 제거해 순서를 고정한다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=http://localhost:[*]")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class MeetingUnsubscribeIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 14, 0, 0);

    @LocalServerPort
    private int port;
    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private MeetingRepository meetingRepository;
    @MockitoSpyBean
    private MeetingMemberRepository meetingMemberRepository;
    @Autowired
    private MeetingMemberService meetingMemberService;
    @MockitoSpyBean
    private MeetingAccessValidator meetingAccessValidator;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private SimpMessagingTemplate messagingTemplate;
    @Autowired
    @Qualifier("clientInboundChannel")
    private AbstractSubscribableChannel clientInboundChannel;
    @Autowired
    @Qualifier("clientOutboundChannel")
    private AbstractSubscribableChannel clientOutboundChannel;
    @Autowired
    @Qualifier("brokerChannel")
    private AbstractSubscribableChannel brokerChannel;

    // 서버가 클라이언트로 내보낸 메시지의 (브로커) 경로. 받는 세션마다 한 건씩 쌓인다
    private final List<String> sentDestinations = new CopyOnWriteArrayList<>();
    private final List<StompTestClient> clients = new ArrayList<>();
    private final List<Runnable> cleanups = new ArrayList<>();

    private Member host;
    private Member member;
    private Meeting meeting;

    @BeforeEach
    void setUp() {
        host = saveMember();
        member = saveMember();
        meeting = saveMeeting();
        intercept(clientOutboundChannel, new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
                if (destination != null) {
                    sentDestinations.add(destination);
                }
                return message;
            }
        });
    }

    @AfterEach
    void tearDown() {
        clients.forEach(StompTestClient::close);
        cleanups.forEach(Runnable::run);
    }

    @Test
    void 나가면_모든_탭에서_그_회의만_구독이_해제된다() throws Exception {
        Meeting other = saveMeeting();
        StompTestClient tab1 = connectAndSubscribe(member, meeting, other);
        StompTestClient tab2 = connectAndSubscribe(member, meeting, other);
        StompTestClient hostTab = connectAndSubscribe(host, meeting);

        assertThat(delete(member, "me")).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(broadcast(meeting)).isEqualTo(1);
        assertThat(hostTab.receive()).contains("destination:" + topic(meeting) + "\n");
        assertThat(broadcast(other)).isEqualTo(2);
        // 나간 회의의 메시지가 왔다면 그것이 먼저 나온다
        assertThat(tab1.receive()).contains("destination:" + topic(other) + "\n");
        assertThat(tab2.receive()).contains("destination:" + topic(other) + "\n");
        awaitProcessed(tab1);
        awaitProcessed(tab2);
    }

    @Test
    void 내보내면_대상의_모든_탭에서_구독이_해제된다() throws Exception {
        StompTestClient tab1 = connectAndSubscribe(member, meeting);
        StompTestClient tab2 = connectAndSubscribe(member, meeting);
        StompTestClient hostTab = connectAndSubscribe(host, meeting);

        assertThat(delete(host, member.getId().toString())).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(broadcast(meeting)).isEqualTo(1);
        assertThat(hostTab.receive()).contains("destination:" + topic(meeting) + "\n");
        // 내보내졌다는 알림도, 회의 메시지도 오지 않고 연결은 유지된다
        awaitProcessed(tab1);
        awaitProcessed(tab2);
    }

    @Test
    void 제거가_롤백되면_구독을_유지한다() throws Exception {
        connectAndSubscribe(member, meeting);

        transactionTemplate.executeWithoutResult(status -> {
            meetingMemberService.leaveMeeting(member.getId(), meeting.getId());
            status.setRollbackOnly();
        });

        assertThat(isMember()).isTrue();
        assertThat(broadcast(meeting)).isEqualTo(1);
    }

    @Test
    void 다시_추가된_멤버는_같은_연결에서_다시_구독할_수_있다() throws Exception {
        StompTestClient client = connectAndSubscribe(member, meeting);
        delete(member, "me");
        assertThat(broadcast(meeting)).isZero();

        addMember(meeting);
        subscribe(client, "again", topic(meeting));
        awaitProcessed(client);

        assertThat(broadcast(meeting)).isEqualTo(1);
    }

    @Test
    void 구독_해제한_ID를_다른_회의에_다시_써도_그_구독은_유지된다() throws Exception {
        Meeting other = saveMeeting();
        StompTestClient client = connect(member);
        subscribe(client, "reused", topic(meeting));
        client.send("UNSUBSCRIBE\nid:reused\n\n\0");
        subscribe(client, "reused", topic(other));
        awaitProcessed(client);

        delete(member, "me");

        assertThat(broadcast(other)).isEqualTo(1);
    }

    // 시간순: 검사 통과 → 제거 커밋 → 등록 → 재확인에서 발견
    @Test
    void 검사_뒤_등록_전에_제거되면_구독이_남지_않는다() throws Exception {
        Runnable removeOnce = removeOnce();
        intercept(clientInboundChannel, new ExecutorChannelInterceptor() {
            @Override
            public Message<?> beforeHandle(Message<?> message, MessageChannel channel, MessageHandler handler) {
                if (isMeetingSubscribe(message, handler)) {
                    removeOnce.run();
                }
                return message;
            }
        });

        assertSubscribeRejectedByRecheck();
    }

    // 시간순: 등록 → 제거 커밋(아직 추적 전이라 해제할 대상을 못 찾음) → 추적 → 재확인에서 발견
    // 나중에 넣은 인터셉터의 afterMessageHandled가 먼저 실행되므로, 추적 전에 제거가 끝난다
    @Test
    void 등록_직후_추적_전에_제거되면_구독이_남지_않는다() throws Exception {
        Runnable removeOnce = removeOnce();
        intercept(clientInboundChannel, new ExecutorChannelInterceptor() {
            @Override
            public void afterMessageHandled(Message<?> message, MessageChannel channel, MessageHandler handler, Exception ex) {
                if (isMeetingSubscribe(message, handler)) {
                    removeOnce.run();
                }
            }
        });

        assertSubscribeRejectedByRecheck();
    }

    // 시간순: 등록·추적 → 재확인이 멤버로 읽음 → 제거 커밋 → 커밋 후 리스너가 추적 목록에서 찾아 해제
    @Test
    void 재확인이_읽은_뒤에_제거되면_커밋_후_해제된다() throws Exception {
        Runnable removeOnce = removeOnce();
        onRecheck(invocation -> {
            Object stillMember = invocation.callRealMethod();
            removeOnce.run();
            return stillMember;
        });
        StompTestClient client = connect(member);
        subscribe(client, "1", topic(meeting));
        awaitProcessed(client);

        assertThat(isMember()).isFalse();
        assertThat(broadcast(meeting)).isZero();
    }

    @Test
    void 재확인_중_DB_오류가_나면_해제하고_500을_보낸다(CapturedOutput output) throws Exception {
        onRecheck(invocation -> {
            throw new DataAccessResourceFailureException("select * from tb_meeting_member");
        });
        StompTestClient client = connect(member);
        subscribe(client, "1", topic(meeting));

        assertError(client, 500, "INTERNAL_SERVER_ERROR", "서버 내부 오류가 발생했습니다.", topic(meeting));
        assertThat(broadcast(meeting)).isZero();
        assertThat(output.getAll()).contains("DataAccessResourceFailureException").doesNotContain("select * from tb_meeting_member");
    }

    @Test
    void 한_탭의_해제가_실패해도_204이고_다른_탭은_해제된다(CapturedOutput output) throws Exception {
        connectAndSubscribe(member, meeting);
        connectAndSubscribe(member, meeting);
        AtomicBoolean failed = new AtomicBoolean();
        intercept(brokerChannel, new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                if (SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) == SimpMessageType.UNSUBSCRIBE
                        && failed.compareAndSet(false, true)) {
                    throw new IllegalStateException("내부 오류 내용");
                }
                return message;
            }
        });

        assertThat(delete(member, "me")).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(isMember()).isFalse();
        assertThat(broadcast(meeting)).isEqualTo(1);
        assertThat(output.getAll()).contains("구독 해제 실패").doesNotContain("내부 오류 내용");
    }

    @Test
    void 프로젝트에서_빠지면_그_프로젝트의_회의만_모든_탭에서_해제된다() throws Exception {
        Meeting second = saveMeeting(meeting.getProject());
        Meeting otherProject = saveMeeting();
        StompTestClient tab1 = connectAndSubscribe(member, meeting, second, otherProject);
        StompTestClient tab2 = connectAndSubscribe(member, meeting, second, otherProject);
        connectAndSubscribe(host, meeting);

        removeFromProjectMeetings();

        assertThat(broadcast(meeting)).isEqualTo(1);
        assertThat(broadcast(second)).isZero();
        assertThat(broadcast(otherProject)).isEqualTo(2);
        assertThat(tab1.receive()).contains("destination:" + topic(otherProject) + "\n");
        assertThat(tab2.receive()).contains("destination:" + topic(otherProject) + "\n");
    }

    @Test
    void 프로젝트_회의_제거가_중간에_실패하면_모두_롤백되고_구독도_유지된다() throws Exception {
        Meeting second = saveMeeting(meeting.getProject());
        connectAndSubscribe(member, meeting, second);
        doThrow(new DataAccessResourceFailureException("실패"))
                .when(meetingMemberRepository).deleteMember(second.getId(), member.getId(), MeetingRole.MEMBER);

        assertThatThrownBy(this::removeFromProjectMeetings).isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(isMember()).isTrue();
        assertThat(broadcast(meeting)).isEqualTo(1);
        assertThat(broadcast(second)).isEqualTo(1);
    }

    private void removeFromProjectMeetings() {
        transactionTemplate.executeWithoutResult(status ->
                meetingMemberService.removeMemberFromProjectMeetings(meeting.getProject().getId(), member.getId()));
    }

    private void assertSubscribeRejectedByRecheck() throws Exception {
        StompTestClient client = connect(member);
        subscribe(client, "1", topic(meeting));

        assertError(client, 403, "MEETING_ACCESS_DENIED", "해당 회의에 접근 권한이 없습니다.", topic(meeting));
        assertThat(isMember()).isFalse();
        assertThat(broadcast(meeting)).isZero();
    }

    // 구독 한 번에 멤버 확인은 두 번(등록 전 검사, 등록 후 재확인) 일어난다. 두 번째에만 끼어든다
    private void onRecheck(Answer<Object> answer) {
        AtomicInteger calls = new AtomicInteger();
        doAnswer(invocation -> calls.incrementAndGet() == 2 ? answer.answer(invocation) : invocation.callRealMethod())
                .when(meetingAccessValidator).validateMember(meeting.getId(), member.getId());
    }

    private Runnable removeOnce() {
        AtomicBoolean removed = new AtomicBoolean();
        return () -> {
            if (removed.compareAndSet(false, true)) {
                meetingMemberService.removeMeetingMember(host.getId(), meeting.getId(), member.getId());
            }
        };
    }

    private boolean isMeetingSubscribe(Message<?> message, MessageHandler handler) {
        return handler instanceof SimpleBrokerMessageHandler
                && SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) == SimpMessageType.SUBSCRIBE
                && topic(meeting).equals(SimpMessageHeaderAccessor.getDestination(message.getHeaders()));
    }

    private void intercept(AbstractSubscribableChannel channel, ChannelInterceptor interceptor) {
        channel.addInterceptor(interceptor);
        cleanups.add(() -> channel.removeInterceptor(interceptor));
    }

    private HttpStatus delete(Member requester, String target) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(jwtTokenProvider.createAccessToken(requester.getId()));
        return (HttpStatus) restTemplate.exchange("/api/meetings/" + meeting.getId() + "/members/" + target,
                HttpMethod.DELETE, new HttpEntity<>(headers), Void.class).getStatusCode();
    }

    // 회의 경로로 메시지를 보내고, 실제로 받는 연결 수를 돌려준다. 브로커는 호출한 스레드에서 바로 나눠 보낸다
    private long broadcast(Meeting target) {
        sentDestinations.clear();
        messagingTemplate.convertAndSend(topic(target), Map.of("type", "TEST"));
        return sentDestinations.stream().filter(topic(target)::equals).count();
    }

    private StompTestClient connectAndSubscribe(Member user, Meeting... meetings) throws Exception {
        StompTestClient client = connect(user);
        for (Meeting target : meetings) {
            subscribe(client, UUID.randomUUID().toString(), topic(target));
        }
        awaitProcessed(client);
        return client;
    }

    private StompTestClient connect(Member user) throws Exception {
        StompTestClient client = StompTestClient.open(port, null);
        clients.add(client);
        client.send("CONNECT\naccept-version:1.2\nAuthorization:Bearer " + jwtTokenProvider.createAccessToken(user.getId()) + "\n\n\0");
        assertThat(client.receive()).startsWith("CONNECTED\n");
        subscribe(client, "errors", "/user/queue/errors");
        return client;
    }

    // 성공한 구독은 응답이 없다. 뒤이어 잘못된 구독을 보내고 그 에러를 받으면, 앞 요청까지 처리가 끝난 것이다
    private void awaitProcessed(StompTestClient client) throws Exception {
        subscribe(client, "await", "/await");
        assertError(client, 400, "INVALID_DESTINATION", "잘못된 구독 경로입니다.", "/await");
    }

    private void assertError(StompTestClient client, int status, String code, String message, String destination) throws Exception {
        String frame = client.receive();
        assertThat(frame).startsWith("MESSAGE\n").contains("\ndestination:/user/queue/errors\n").endsWith("\0");
        JsonNode body = objectMapper.readTree(frame.substring(frame.indexOf("\n\n") + 2, frame.length() - 1));
        assertThat(body).isEqualTo(objectMapper.createObjectNode().put("status", status).put("success", false)
                .put("code", code).put("message", message).put("destination", destination));
    }

    private static void subscribe(StompTestClient client, String id, String destination) {
        client.send("SUBSCRIBE\nid:" + id + "\ndestination:" + destination + "\n\n\0");
    }

    private static String topic(Meeting meeting) {
        return "/topic/meetings/" + meeting.getId();
    }

    private boolean isMember() {
        return meetingMemberRepository.existsById(new MeetingMemberId(meeting.getId(), member.getId()));
    }

    private Member saveMember() {
        return memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이"));
    }

    // host가 방장, member가 일반 멤버인 회의
    private Meeting saveMeeting() {
        return saveMeeting(projectRepository.save(Project.create("프로젝트", NOW)));
    }

    private Meeting saveMeeting(Project project) {
        Meeting saved = meetingRepository.save(Meeting.start(project, "회의", NOW));
        meetingMemberRepository.save(MeetingMember.host(saved, host, NOW));
        addMember(saved);
        return saved;
    }

    private void addMember(Meeting target) {
        meetingMemberRepository.save(MeetingMember.member(target, member, NOW));
    }
}
