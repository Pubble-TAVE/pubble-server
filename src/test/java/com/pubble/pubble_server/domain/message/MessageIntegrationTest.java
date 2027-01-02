package com.pubble.pubble_server.domain.message;

import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.service.MeetingService;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.message.dto.ReadMessageRequest;
import com.pubble.pubble_server.domain.message.dto.SendMessageRequest;
import com.pubble.pubble_server.domain.message.event.MessageCreatedEvent;
import com.pubble.pubble_server.domain.message.service.MessageService;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.StompTestClient;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

// 실제 서버·MySQL에서 메시지 전송과 읽음을 검증. 웹소켓으로 보내는 흐름과 서비스 규칙을 함께 본다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=http://localhost:[*]")
@Import({TestcontainersConfiguration.class, MessageIntegrationTest.EventRecorder.class})
class MessageIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 31, 14, 0, 0);

    // MessageCreatedEventListener처럼, 저장이 확정된 뒤의 이벤트만 받는다
    @TestConfiguration
    static class EventRecorder {

        final List<MessageCreatedEvent> events = new CopyOnWriteArrayList<>();

        @TransactionalEventListener
        void record(MessageCreatedEvent event) {
            events.add(event);
        }
    }

    @LocalServerPort
    private int port;
    @Autowired
    private MessageService messageService;
    @Autowired
    private MeetingService meetingService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectMemberRepository projectMemberRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EventRecorder recorder;

    private Long projectId;
    private Long memberId;
    private Long meetingId;

    @BeforeEach
    void setUp() {
        recorder.events.clear();
        Project project = projectRepository.save(Project.create("프로젝트", NOW));
        projectId = project.getId();
        Member member = saveMember();
        memberId = member.getId();
        projectMemberRepository.save(ProjectMember.create(project, member, ProjectMemberRole.LEADER, NOW));
        meetingId = createMeeting();
    }

    @Test
    void 웹소켓으로_보낸_메시지가_저장되고_이벤트가_발행된다() throws Exception {
        try (StompTestClient client = connect()) {
            client.send(sendFrame("messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕하세요\",\"replyToMessageId\":null}"));

            await().atMost(10, TimeUnit.SECONDS).until(() -> recorder.events.size() == 1);
        }

        Map<String, Object> row = jdbcTemplate.queryForMap("select * from tb_message where meeting_id = ?", meetingId);
        Long agendaId = jdbcTemplate.queryForObject("select id from tb_agenda where meeting_id = ?", Long.class, meetingId);
        assertThat(row).containsEntry("content", "안녕하세요").containsEntry("client_message_id", "c1")
                .containsEntry("sender_type", "MEMBER").containsEntry("sender_member_id", memberId)
                .containsEntry("message_type", "TEXT").containsEntry("agenda_id", agendaId)
                .containsEntry("reply_to_message_id", null).containsEntry("metadata_json", null);
        assertThat(recorder.events.get(0)).isEqualTo(new MessageCreatedEvent(meetingId, agendaId,
                new MessageCreatedEvent.MessageSnapshot((Long) row.get("id"), "MEMBER", memberId, "TEXT", "안녕하세요", null,
                        ((LocalDateTime) row.get("c_date")).atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime()), "c1"));
    }

    @Test
    void 웹소켓으로_보낸_읽음이_저장된다() throws Exception {
        Long messageId = send("c1", null);

        try (StompTestClient client = connect()) {
            client.send(sendFrame("read", "{\"lastReadMessageId\":" + messageId + "}"));

            await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> assertThat(lastRead()).isEqualTo(messageId));
        }
    }

    // 잘못된 요청 뒤에 보낸 정상 메시지만 저장되면, 앞 요청은 거절됐고 연결은 유지됐다는 뜻이다
    @ParameterizedTest
    @ValueSource(strings = {"{}", "not-json", "{\"clientMessageId\":\"c1\",\"content\":\"  \"}", "{\"content\":\"안녕\"}", "TOO_LONG"})
    void 잘못된_본문은_저장하지_않고_연결은_유지한다(String body) throws Exception {
        String invalid = body.equals("TOO_LONG") ? "{\"clientMessageId\":\"c1\",\"content\":\"" + "가".repeat(1001) + "\"}" : body;

        try (StompTestClient client = connect()) {
            client.send(sendFrame("messages", invalid));
            client.send(sendFrame("messages", "{\"clientMessageId\":\"ok\",\"content\":\"" + "가".repeat(1000) + "\"}"));

            await().atMost(10, TimeUnit.SECONDS).until(() -> !recorder.events.isEmpty());
            // 같은 연결의 요청은 순서대로 처리되지만, 잘못된 요청의 이벤트가 늦게라도 오지 않는지 잠시 더 기다려 확인한다
            Thread.sleep(300);
        }

        assertThat(recorder.events).extracting(MessageCreatedEvent::clientMessageId).containsExactly("ok");
        assertThat(messageCount()).isEqualTo(1);
    }

    @Test
    void 답장은_같은_회의의_메시지에만_할_수_있다() {
        Long target = send("c1", null);
        Long reply = send("c2", target);
        assertThat(jdbcTemplate.queryForObject("select reply_to_message_id from tb_message where id = ?", Long.class, reply))
                .isEqualTo(target);

        Long firstMeetingId = meetingId;
        meetingId = createMeeting();
        assertErrorCode(() -> send("c3", target), ErrorCode.REPLY_TARGET_NOT_FOUND);
        assertErrorCode(() -> send("c3", Long.MAX_VALUE), ErrorCode.REPLY_TARGET_NOT_FOUND);
        assertThat(messageCount()).isZero();
        assertThat(meetingId).isNotEqualTo(firstMeetingId);
    }

    @Test
    void 진행_중인_안건이_없으면_안건_없이_저장한다() {
        completeAgenda();

        send("c1", null);

        assertThat(recorder.events.get(0).agendaId()).isNull();
    }

    @Test
    void 없는_회의_멤버가_아닌_사람_종료된_회의의_전송을_거절한다() {
        Long outsiderId = saveMember().getId();
        SendMessageRequest request = new SendMessageRequest("c1", "안녕", null);

        assertErrorCode(() -> messageService.sendMessage(memberId, Long.MAX_VALUE, request), ErrorCode.MEETING_NOT_FOUND);
        assertErrorCode(() -> messageService.sendMessage(outsiderId, meetingId, request), ErrorCode.MEETING_ACCESS_DENIED);
        endMeeting();
        assertErrorCode(() -> messageService.sendMessage(memberId, meetingId, request), ErrorCode.MEETING_NOT_IN_PROGRESS);
        assertThat(messageCount()).isZero();
        assertThat(recorder.events).isEmpty();
    }

    @Test
    void 같은_메시지를_동시에_여러_번_보내도_한_번만_저장하고_이벤트도_한_번만_발행한다() throws Exception {
        int count = 5;
        CyclicBarrier barrier = new CyclicBarrier(count);
        ExecutorService executor = Executors.newFixedThreadPool(count);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                results.add(executor.submit(() -> {
                    barrier.await();
                    messageService.sendMessage(memberId, meetingId, new SendMessageRequest("same", "안녕", null));
                    return null;
                }));
            }
            for (Future<?> result : results) {
                result.get(20, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(messageCount()).isEqualTo(1);
        assertThat(recorder.events).hasSize(1);
    }

    @Test
    void 읽음_위치는_앞으로만_움직이고_종료된_회의에서도_바뀐다() {
        Long first = send("c1", null);
        Long second = send("c2", null);

        read(first);
        assertThat(lastRead()).isEqualTo(first);
        endMeeting();
        read(second);
        assertThat(lastRead()).isEqualTo(second);
        read(first);
        assertThat(lastRead()).isEqualTo(second);
    }

    @Test
    void 없는_회의_멤버가_아닌_사람_다른_회의_메시지의_읽음을_거절한다() {
        Long messageId = send("c1", null);
        Long outsiderId = saveMember().getId();
        ReadMessageRequest request = new ReadMessageRequest(messageId);

        assertErrorCode(() -> messageService.readMessage(memberId, Long.MAX_VALUE, request), ErrorCode.MEETING_NOT_FOUND);
        assertErrorCode(() -> messageService.readMessage(outsiderId, meetingId, request), ErrorCode.MEETING_ACCESS_DENIED);
        meetingId = createMeeting();
        assertErrorCode(() -> read(messageId), ErrorCode.MESSAGE_NOT_FOUND);
        assertThat(lastRead()).isNull();
    }

    private Long send(String clientMessageId, Long replyTo) {
        messageService.sendMessage(memberId, meetingId, new SendMessageRequest(clientMessageId, "안녕", replyTo));
        return recorder.events.get(recorder.events.size() - 1).message().messageId();
    }

    private void read(Long messageId) {
        messageService.readMessage(memberId, meetingId, new ReadMessageRequest(messageId));
    }

    private Long createMeeting() {
        return meetingService.createMeeting(memberId, projectId,
                new CreateMeetingRequest("회의", List.of(), new CreateMeetingRequest.FirstAgenda("안건"))).meetingId();
    }

    // 안건 종료 API가 없어 상태를 DB에서 직접 바꾼다
    private void completeAgenda() {
        jdbcTemplate.update("update tb_agenda set status = 'COMPLETED' where meeting_id = ?", meetingId);
    }

    private void endMeeting() {
        completeAgenda();
        meetingService.endMeeting(memberId, meetingId);
    }

    private int messageCount() {
        return jdbcTemplate.queryForObject("select count(*) from tb_message where meeting_id = ?", Integer.class, meetingId);
    }

    private Long lastRead() {
        return jdbcTemplate.queryForObject("select last_read_message_id from mp_meeting_member where meeting_id = ? and member_id = ?",
                Long.class, meetingId, memberId);
    }

    private Member saveMember() {
        return memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "퍼블이"));
    }

    private StompTestClient connect() throws Exception {
        StompTestClient client = StompTestClient.open(port, null);
        client.send("CONNECT\naccept-version:1.2\nAuthorization:Bearer " + jwtTokenProvider.createAccessToken(memberId) + "\n\n\0");
        assertThat(client.receive()).startsWith("CONNECTED\n");
        return client;
    }

    private String sendFrame(String path, String body) {
        return "SEND\ndestination:/app/meetings/" + meetingId + "/" + path + "\ncontent-type:application/json\n\n" + body + "\0";
    }

    private static void assertErrorCode(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(errorCode);
    }
}
