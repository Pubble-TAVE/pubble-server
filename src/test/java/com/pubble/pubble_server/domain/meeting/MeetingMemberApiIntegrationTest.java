package com.pubble.pubble_server.domain.meeting;

import com.jayway.jsonpath.JsonPath;
import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersRequest;
import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.service.MeetingMemberService;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 실제 MySQL(Testcontainers)에서 회의 멤버 API 흐름과 동시 추가를 검증
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MeetingMemberApiIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 14, 0, 0);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectMemberRepository projectMemberRepository;
    @Autowired
    private MeetingMemberService meetingMemberService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private Long projectId;
    private Long hostId;
    private Long teammateId;
    private Long newbieId;
    private long meetingId;

    // 팀원 3명(방장·팀원·신규) 중 방장과 팀원만 회의 멤버인 회의를 만든다
    @BeforeEach
    void setUp() throws Exception {
        Project project = projectRepository.save(Project.create("프로젝트", NOW));
        String emailSuffix = "+" + project.getId() + "@pubble.com";
        Member host = memberRepository.save(Member.create("host" + emailSuffix, "방장"));
        Member teammate = memberRepository.save(Member.create("mate" + emailSuffix, "팀원"));
        Member newbie = memberRepository.save(Member.create("new" + emailSuffix, "신규"));
        projectMemberRepository.save(ProjectMember.create(project, host, ProjectMemberRole.LEADER, NOW));
        projectMemberRepository.save(ProjectMember.create(project, teammate, ProjectMemberRole.MEMBER, NOW));
        projectMemberRepository.save(ProjectMember.create(project, newbie, ProjectMemberRole.MEMBER, NOW));
        projectId = project.getId();
        hostId = host.getId();
        teammateId = teammate.getId();
        newbieId = newbie.getId();

        String created = mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "회의", "memberIds": [%d], "agenda": {"title": "안건"}}
                                """.formatted(teammateId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        meetingId = ((Number) JsonPath.read(created, "$.data.meetingId")).longValue();
    }

    @Test
    void 멤버_추가부터_내보내기와_나가기까지_전체_흐름() throws Exception {
        // 목록: 방장이 먼저, 본인만 isMe
        mockMvc.perform(get("/api/meetings/{meetingId}/members", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.members.length()").value(2))
                .andExpect(jsonPath("$.data.members[0].memberId").value(hostId))
                .andExpect(jsonPath("$.data.members[0].role").value("HOST"))
                .andExpect(jsonPath("$.data.members[0].isMe").value(false))
                .andExpect(jsonPath("$.data.members[1].memberId").value(teammateId))
                .andExpect(jsonPath("$.data.members[1].isMe").value(true));

        // 추가 전: 신규 팀원은 회의 멤버가 아니라 목록·상세·멤버 목록 모두 볼 수 없다
        mockMvc.perform(get("/api/meetings/{meetingId}/members", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(newbieId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(newbieId)))
                .andExpect(jsonPath("$.data.meetings").isEmpty());

        // 일반 멤버는 추가할 수 없다
        mockMvc.perform(post("/api/meetings/{meetingId}/members", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teammateId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberIds\": [%d]}".formatted(newbieId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_ONLY"));

        // 추가: 신규는 added, 이미 멤버인 팀원은 already
        mockMvc.perform(post("/api/meetings/{meetingId}/members", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberIds\": [%d, %d]}".formatted(newbieId, teammateId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.addedMembers.length()").value(1))
                .andExpect(jsonPath("$.data.addedMembers[0].memberId").value(newbieId))
                .andExpect(jsonPath("$.data.addedMembers[0].name").value("신규"))
                .andExpect(jsonPath("$.data.addedMembers[0].role").value("MEMBER"))
                .andExpect(jsonPath("$.data.alreadyMemberIds[0]").value(teammateId));

        // 추가 후: 신규 팀원이 회의 상세·목록에서 회의를 본다
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(newbieId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myRole").value("MEMBER"));
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(newbieId)))
                .andExpect(jsonPath("$.data.meetings[0].meetingId").value(meetingId));

        // 내보내기: 방장 자신은 409, 신규는 204, 다시 내보내면 404
        mockMvc.perform(delete("/api/meetings/{meetingId}/members/{memberId}", meetingId, hostId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_CANNOT_BE_REMOVED"));
        mockMvc.perform(delete("/api/meetings/{meetingId}/members/{memberId}", meetingId, newbieId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/meetings/{meetingId}/members/{memberId}", meetingId, newbieId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEETING_MEMBER_NOT_FOUND"));

        // 내보낸 뒤: 상세 403, 목록에서 사라짐
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(newbieId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(newbieId)))
                .andExpect(jsonPath("$.data.meetings").isEmpty());

        // 나가기: 방장은 409, 팀원은 204 후 접근 불가, 다시 나가면 403
        mockMvc.perform(delete("/api/meetings/{meetingId}/members/me", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_CANNOT_LEAVE"));
        mockMvc.perform(delete("/api/meetings/{meetingId}/members/me", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/meetings/{meetingId}/members/me", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));

        assertThat(jdbcTemplate.queryForList("select member_id from mp_meeting_member where meeting_id = ?", Long.class, meetingId))
                .containsExactly(hostId);
    }

    @Test
    void 삭제된_회의의_멤버_API는_404() throws Exception {
        mockMvc.perform(delete("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/meetings/{meetingId}/members", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEETING_NOT_FOUND"));
        mockMvc.perform(delete("/api/meetings/{meetingId}/members/me", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isNotFound());
    }

    @Test
    void 같은_회원을_동시에_추가해도_500_없이_한_요청만_추가하고_나머지는_이미_멤버로_처리한다() throws Exception {
        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<AddMeetingMembersResponse>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                Callable<AddMeetingMembersResponse> task = () -> {
                    ready.countDown();
                    start.await();
                    return meetingMemberService.addMeetingMembers(hostId, meetingId, new AddMeetingMembersRequest(List.of(newbieId)));
                };
                futures.add(executor.submit(task));
            }
            ready.await(5, TimeUnit.SECONDS);
            start.countDown();

            List<AddMeetingMembersResponse> responses = new ArrayList<>();
            for (Future<AddMeetingMembersResponse> future : futures) {
                responses.add(future.get(10, TimeUnit.SECONDS));
            }

            assertThat(responses).filteredOn(response -> !response.addedMembers().isEmpty()).hasSize(1);
            assertThat(responses).filteredOn(response -> response.alreadyMemberIds().contains(newbieId)).hasSize(threads - 1);
            assertThat(jdbcTemplate.queryForObject(
                    "select count(*) from mp_meeting_member where meeting_id = ? and member_id = ?", Integer.class, meetingId, newbieId))
                    .isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    private String bearer(Long memberId) {
        return "Bearer " + jwtTokenProvider.createAccessToken(memberId);
    }
}
