package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.meeting.service.MeetingMemberService;
import com.pubble.pubble_server.domain.meeting.service.MeetingService;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.message.repository.MessageRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.StompTestClient;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

// 실제 서버·MySQL에서 전송·구독·이벤트의 전체 흐름을 검증. 실패는 요청한 탭에만, 이벤트는 구독 중인 멤버에게만 간다
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "websocket.allowed-origins=http://localhost:[*]")
@Import(TestcontainersConfiguration.class)
class WebSocketMergedFlowIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 31, 14, 0, 0);

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectMemberRepository projectMemberRepository;
    @Autowired
    private MeetingRepository meetingRepository;
    @Autowired
    private MeetingMemberRepository meetingMemberRepository;
    @Autowired
    private MeetingService meetingService;
    @Autowired
    private MeetingMemberService meetingMemberService;
    @MockitoSpyBean
    private MessageRepository messageRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<StompTestClient> clients = new ArrayList<>();
    private Member host;
    private Member member;
    private Member outsider;
    private Long meetingId;

    @BeforeEach
    void setUp() {
        host = saveMember();
        member = saveMember();
        outsider = saveMember();
        Project project = projectRepository.save(Project.create("프로젝트", NOW));
        projectMemberRepository.save(ProjectMember.create(project, host, ProjectMemberRole.LEADER, NOW));
        meetingId = meetingService.createMeeting(host.getId(), project.getId(),
                new CreateMeetingRequest("회의", List.of(), new CreateMeetingRequest.FirstAgenda("안건"))).meetingId();
        meetingMemberRepository.save(MeetingMember.member(meetingRepository.findById(meetingId).orElseThrow(), member, NOW));
    }

    @AfterEach
    void tearDown() {
        clients.forEach(StompTestClient::close);
    }

    @Test
    void 멤버가_아니면_전송과_읽음_모두_MEETING_ACCESS_DENIED() throws Exception {
        StompTestClient client = connect(outsider);

        send(client, meetingId, "messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕\"}");
        assertThat(error(client)).isEqualTo(body(ErrorCode.MEETING_ACCESS_DENIED).put("clientMessageId", "c1"));
        send(client, meetingId, "read", "{\"lastReadMessageId\":1}");
        assertThat(error(client)).isEqualTo(body(ErrorCode.MEETING_ACCESS_DENIED));
    }

    @Test
    void 전송과_읽음의_에러_코드가_그대로_전달된다() throws Exception {
        StompTestClient client = connect(member);

        send(client, meetingId, "messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕\",\"replyToMessageId\":999999}");
        assertThat(error(client)).isEqualTo(body(ErrorCode.REPLY_TARGET_NOT_FOUND).put("clientMessageId", "c1"));
        send(client, meetingId, "read", "{\"lastReadMessageId\":999999}");
        assertThat(error(client)).isEqualTo(body(ErrorCode.MESSAGE_NOT_FOUND));

        jdbcTemplate.update("update tb_agenda set status = 'COMPLETED' where meeting_id = ?", meetingId);
        meetingService.endMeeting(host.getId(), meetingId);
        send(client, meetingId, "messages", "{\"clientMessageId\":\"c2\",\"content\":\"안녕\"}");
        assertThat(error(client)).isEqualTo(body(ErrorCode.MEETING_NOT_IN_PROGRESS).put("clientMessageId", "c2"));
    }

    @Test
    void 입력값_오류와_읽을_수_없는_본문() throws Exception {
        StompTestClient client = connect(member);

        send(client, meetingId, "messages", "{\"clientMessageId\":\"c1\",\"content\":\" \"}");
        ObjectNode sendError = body(ErrorCode.INVALID_REQUEST).put("clientMessageId", "c1");
        sendError.putArray("errors").addObject().put("field", "content").put("reason", "메시지 내용은 비어있을 수 없습니다.");
        assertThat(error(client)).isEqualTo(sendError);

        send(client, meetingId, "read", "{}");
        ObjectNode readError = body(ErrorCode.INVALID_REQUEST);
        readError.putArray("errors").addObject().put("field", "lastReadMessageId").put("reason", "마지막으로 읽은 메시지 ID는 필수입니다.");
        assertThat(error(client)).isEqualTo(readError);

        send(client, meetingId, "messages", "not-json");
        assertThat(error(client)).isEqualTo(body(ErrorCode.INVALID_REQUEST));
    }

    @Test
    void 저장_중_DB_오류는_500과_clientMessageId를_보낸다() throws Exception {
        doThrow(new DataAccessResourceFailureException("insert into tb_message")).when(messageRepository).save(any());
        StompTestClient client = connect(member);

        send(client, meetingId, "messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕\"}");

        assertThat(error(client)).isEqualTo(body(ErrorCode.INTERNAL_SERVER_ERROR).put("clientMessageId", "c1"));
    }

    @Test
    void 없는_회의는_MEETING_NOT_FOUND() throws Exception {
        StompTestClient client = connect(member);

        send(client, Long.MAX_VALUE, "messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕\"}");

        assertThat(error(client)).isEqualTo(body(ErrorCode.MEETING_NOT_FOUND).put("clientMessageId", "c1"));
    }

    @Test
    void 실패는_요청한_탭에만_간다() throws Exception {
        StompTestClient requested = connect(outsider);
        StompTestClient otherTab = connect(outsider);

        send(requested, meetingId, "messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕\"}");
        send(requested, meetingId, "read", "{\"lastReadMessageId\":1}");
        error(requested);
        error(requested);

        awaitProcessed(otherTab);
        awaitProcessed(requested);
    }

    @Test
    void 전송한_메시지를_구독_중인_모든_탭이_받고_멤버가_아니면_받지_못한다() throws Exception {
        StompTestClient sender = connectAndSubscribe(host);
        StompTestClient senderOtherTab = connectAndSubscribe(host);
        StompTestClient memberTab = connectAndSubscribe(member);
        StompTestClient outsiderTab = connect(outsider);
        outsiderTab.send("SUBSCRIBE\nid:meeting\ndestination:/topic/meetings/" + meetingId + "\n\n\0");
        assertThat(error(outsiderTab).get("code").asText()).isEqualTo("MEETING_ACCESS_DENIED");

        send(sender, meetingId, "messages", "{\"clientMessageId\":\"c1\",\"content\":\"안녕하세요\"}");

        for (StompTestClient receiver : List.of(sender, senderOtherTab, memberTab)) {
            JsonNode event = event(receiver);
            assertThat(event.get("type").asText()).isEqualTo("MESSAGE_CREATED");
            assertThat(event.get("meetingId").asLong()).isEqualTo(meetingId);
            assertThat(event.at("/payload/clientMessageId").asText()).isEqualTo("c1");
            assertThat(event.at("/payload/message/content").asText()).isEqualTo("안녕하세요");
            assertThat(event.at("/payload/message/senderMemberId").asLong()).isEqualTo(host.getId());
            awaitProcessed(receiver);
        }
        awaitProcessed(outsiderTab);

        meetingMemberService.leaveMeeting(member.getId(), meetingId);
        send(sender, meetingId, "messages", "{\"clientMessageId\":\"c2\",\"content\":\"두 번째\"}");
        assertThat(event(sender).at("/payload/clientMessageId").asText()).isEqualTo("c2");
        awaitProcessed(memberTab);
    }

    private JsonNode event(StompTestClient client) throws Exception {
        String frame = client.receive();
        assertThat(frame).startsWith("MESSAGE\n").contains("\ndestination:/topic/meetings/" + meetingId + "\n");
        return objectMapper.readTree(frame.substring(frame.indexOf("\n\n") + 2, frame.length() - 1));
    }

    private void send(StompTestClient client, Long targetMeetingId, String path, String body) {
        client.send("SEND\ndestination:/app/meetings/" + targetMeetingId + "/" + path + "\ncontent-type:application/json\n\n" + body + "\0");
    }

    private JsonNode error(StompTestClient client) throws Exception {
        String frame = client.receive();
        assertThat(frame).startsWith("MESSAGE\n").contains("\ndestination:/user/queue/errors\n").endsWith("\0");
        return objectMapper.readTree(frame.substring(frame.indexOf("\n\n") + 2, frame.length() - 1));
    }

    private ObjectNode body(ErrorCode errorCode) {
        return objectMapper.createObjectNode().put("status", errorCode.getStatus().value()).put("success", false)
                .put("code", errorCode.name()).put("message", errorCode.getMessage());
    }

    // 다음에 온 프레임이 이 에러면, 그 전에 다른 메시지는 오지 않았다
    private void awaitProcessed(StompTestClient client) throws Exception {
        client.send("SUBSCRIBE\nid:await\ndestination:/await\n\n\0");
        assertThat(error(client)).isEqualTo(body(ErrorCode.INVALID_DESTINATION).put("destination", "/await"));
    }

    private StompTestClient connectAndSubscribe(Member user) throws Exception {
        StompTestClient client = connect(user);
        client.send("SUBSCRIBE\nid:meeting\ndestination:/topic/meetings/" + meetingId + "\n\n\0");
        awaitProcessed(client);
        return client;
    }

    private StompTestClient connect(Member user) throws Exception {
        StompTestClient client = StompTestClient.open(port, null);
        clients.add(client);
        client.send("CONNECT\naccept-version:1.2\nAuthorization:Bearer " + jwtTokenProvider.createAccessToken(user.getId()) + "\n\n\0");
        assertThat(client.receive()).startsWith("CONNECTED\n");
        client.send("SUBSCRIBE\nid:errors\ndestination:/user/queue/errors\n\n\0");
        awaitProcessed(client);
        return client;
    }

    private Member saveMember() {
        return memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이"));
    }
}
