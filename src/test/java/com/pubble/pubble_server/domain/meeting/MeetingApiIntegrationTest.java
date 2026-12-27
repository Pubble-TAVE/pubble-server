package com.pubble.pubble_server.domain.meeting;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 실제 MySQL(Testcontainers)에서 회의 API 전체 흐름 검증: 생성 → 목록 → 조회 → 수정 → 종료 → 삭제
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MeetingApiIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 14, 0, 0);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectMemberRepository projectMemberRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private Long projectId;
    private Long hostId;
    private Long teammateId;
    private Long bystanderId;
    private Long outsiderId;

    @BeforeEach
    void setUp() {
        Project project = projectRepository.save(Project.create("프로젝트", NOW));
        String emailSuffix = "+" + project.getId() + "@pubble.com";
        Member host = memberRepository.save(Member.create("host" + emailSuffix, "방장"));
        Member teammate = memberRepository.save(Member.create("mate" + emailSuffix, "팀원"));
        Member bystander = memberRepository.save(Member.create("by" + emailSuffix, "회의에 없는 팀원"));
        Member outsider = memberRepository.save(Member.create("out" + emailSuffix, "외부인"));
        projectMemberRepository.save(ProjectMember.create(project, host, ProjectMemberRole.LEADER, NOW));
        projectMemberRepository.save(ProjectMember.create(project, teammate, ProjectMemberRole.MEMBER, NOW));
        projectMemberRepository.save(ProjectMember.create(project, bystander, ProjectMemberRole.MEMBER, NOW));
        projectId = project.getId();
        hostId = host.getId();
        teammateId = teammate.getId();
        bystanderId = bystander.getId();
        outsiderId = outsider.getId();
    }

    @Test
    void 회의_생성부터_삭제까지_전체_흐름() throws Exception {
        // 생성: 회의·방장·지정한 회의 멤버·첫 안건이 함께 저장된다 (bystander는 팀원이지만 회의 멤버로 지정하지 않음)
        String created = mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "12월 2주차 정기 회의", "memberIds": [%d], "agenda": {"title": "MVP 기능 범위 확정"}}
                                """.formatted(teammateId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.hostMemberId").value(hostId))
                .andExpect(jsonPath("$.data.memberCount").value(2))
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.agenda.status").value("IN_PROGRESS"))
                .andReturn().getResponse().getContentAsString();
        long meetingId = ((Number) JsonPath.read(created, "$.data.meetingId")).longValue();
        String startedAt = JsonPath.read(created, "$.data.startedAt");

        assertThat(jdbcTemplate.queryForObject(
                "select role from mp_meeting_member where meeting_id = ? and member_id = ?", String.class, meetingId, hostId))
                .isEqualTo("HOST");
        assertThat(jdbcTemplate.queryForObject(
                "select role from mp_meeting_member where meeting_id = ? and member_id = ?", String.class, meetingId, teammateId))
                .isEqualTo("MEMBER");
        assertThat(jdbcTemplate.queryForObject(
                "select sort_order from tb_agenda where meeting_id = ?", Integer.class, meetingId))
                .isEqualTo(1);

        // 목록: 진행 중 안건과 방장이 포함된다
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetings[0].meetingId").value(meetingId))
                .andExpect(jsonPath("$.data.meetings[0].hostMemberId").value(hostId))
                .andExpect(jsonPath("$.data.meetings[0].currentAgenda.title").value("MVP 기능 범위 확정"))
                .andExpect(jsonPath("$.data.hasNext").value(false));

        // 회의 멤버가 아닌 팀원의 목록에는 이 회의가 없다 (빈 목록 200)
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(bystanderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetings").isEmpty())
                .andExpect(jsonPath("$.data.hasNext").value(false));

        // 프로젝트 밖 사람은 목록·조회 불가
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(outsiderId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROJECT_ACCESS_DENIED"));
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(outsiderId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));

        // 같은 프로젝트 팀원이어도 회의 멤버가 아니면 조회·수정 불가
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(bystanderId)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(bystanderId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));

        // 조회: 저장된 시각이 생성 응답과 같다 (초 단위 저장)
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.data.startedAt").value(startedAt))
                .andExpect(jsonPath("$.data.currentAgenda.title").value("MVP 기능 범위 확정"));

        // 수정: 일반 회의 멤버면 403 MEETING_HOST_ONLY, 방장이면 성공
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(teammateId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_ONLY"));
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("바꾼 이름"))
                .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

        // 종료된 회의는 수정 불가
        changeAgendaStatus(meetingId, "COMPLETED");
        endMeeting(meetingId, hostId).andExpect(status().isOk());
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"또 바꾼 이름\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_ALREADY_COMPLETED"));

        // 삭제: 행은 남고 이후 조회·재삭제는 404, 목록에서도 빠진다
        mockMvc.perform(delete("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEETING_DELETE_SUCCESS"))
                .andExpect(jsonPath("$.data.deletedAt").isNotEmpty());
        assertThat(jdbcTemplate.queryForObject("select count(*) from tb_meeting where id = ?", Integer.class, meetingId))
                .isEqualTo(1);
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(jsonPath("$.data.meetings").isEmpty());
    }

    @Test
    void memberIds를_생략하면_프로젝트_팀원_전원이_회의_멤버가_된다() throws Exception {
        String created = mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "전체 회의", "agenda": {"title": "안건"}}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.memberCount").value(3))
                .andReturn().getResponse().getContentAsString();
        long meetingId = ((Number) JsonPath.read(created, "$.data.meetingId")).longValue();

        assertThat(jdbcTemplate.queryForList(
                "select member_id from mp_meeting_member where meeting_id = ? and role = 'MEMBER'", Long.class, meetingId))
                .containsExactlyInAnyOrder(teammateId, bystanderId);
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(bystanderId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myRole").value("MEMBER"));
    }

    @Test
    void 팀원이_아닌_회원을_지정하면_400이고_회의는_저장되지_않는다() throws Exception {
        mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "회의", "memberIds": [%d, %d], "agenda": {"title": "안건"}}
                                """.formatted(teammateId, outsiderId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_PROJECT_MEMBER_INCLUDED"))
                .andExpect(jsonPath("$.data.invalidMemberIds[0]").value(outsiderId))
                .andExpect(jsonPath("$.data.invalidMemberIds.length()").value(1));

        assertThat(jdbcTemplate.queryForObject("select count(*) from tb_meeting where project_id = ?", Integer.class, projectId))
                .isZero();
        // 테스트끼리 DB를 공유하므로 이 프로젝트의 회의에 딸린 행만 센다
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from mp_meeting_member mm join tb_meeting m on m.id = mm.meeting_id where m.project_id = ?",
                Integer.class, projectId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from tb_agenda a join tb_meeting m on m.id = a.meeting_id where m.project_id = ?",
                Integer.class, projectId)).isZero();
    }

    @Test
    void 삭제된_프로젝트에는_회의를_만들_수_없다() throws Exception {
        jdbcTemplate.update("update tb_project set d_date = ? where id = ?", NOW, projectId);

        mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"회의\", \"agenda\": {\"title\": \"안건\"}}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT_NOT_FOUND"));
    }

    @Test
    void 진행_중인_안건을_끝낸_뒤_JWT로_종료하면_상태와_시각만_바뀌고_나머지_데이터는_유지된다() throws Exception {
        long meetingId = createMeeting();
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isOk());
        // 종료가 수정 시각을 건드리면 드러나도록 과거 시각으로 바꿔 둔다
        jdbcTemplate.update("update tb_meeting set u_date = ? where id = ?", NOW, meetingId);

        // 생성 직후에는 첫 안건이 진행 중이라 종료할 수 없고 아무것도 바뀌지 않는다
        assertThat(findAgendas(meetingId)).extracting(agenda -> agenda.get("status")).containsExactly("IN_PROGRESS");
        Map<String, Object> before = findMeeting(meetingId);
        endMeeting(meetingId, hostId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_HAS_ACTIVE_AGENDA"))
                .andExpect(jsonPath("$.message").value("진행 중인 안건을 먼저 종료해 주세요."));
        assertThat(findMeeting(meetingId)).isEqualTo(before);

        changeAgendaStatus(meetingId, "COMPLETED");
        List<Map<String, Object>> agendas = findAgendas(meetingId);
        List<Map<String, Object>> members = findMembers(meetingId);

        String ended = mockMvc.perform(post("/api/meetings/{meetingId}/end", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEETING_END_SUCCESS"))
                .andExpect(jsonPath("$.data.meetingId").value(meetingId))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString();
        String endedAt = JsonPath.read(ended, "$.data.endedAt");

        assertThat(endedAt).endsWith("+09:00");
        Map<String, Object> after = findMeeting(meetingId);
        assertThat(after).containsEntry("status", "COMPLETED")
                .containsEntry("e_date", OffsetDateTime.parse(endedAt).toLocalDateTime());
        // 상태와 종료 시각 외의 컬럼(제목·시작·수정·삭제 시각 등)은 종료 전과 같다
        before.remove("status");
        before.remove("e_date");
        assertThat(after).containsAllEntriesOf(before);
        assertThat(findAgendas(meetingId)).isEqualTo(agendas);
        assertThat(findMembers(meetingId)).isEqualTo(members);
    }

    @Test
    void 종료할_수_없는_요청은_거절되고_회의가_바뀌지_않는다() throws Exception {
        long meetingId = createMeeting();
        changeAgendaStatus(meetingId, "COMPLETED");
        Map<String, Object> before = findMeeting(meetingId);

        mockMvc.perform(post("/api/meetings/{meetingId}/end", meetingId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        endMeeting(meetingId, outsiderId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));
        endMeeting(meetingId, bystanderId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));
        endMeeting(meetingId, teammateId)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_ONLY"))
                .andExpect(jsonPath("$.message").value("회의 방장만 종료할 수 있습니다."));
        endMeeting(Long.MAX_VALUE, hostId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEETING_NOT_FOUND"));

        assertThat(findMeeting(meetingId)).isEqualTo(before);
    }

    @Test
    void 대기_중인_안건만_있으면_다른_회의에_진행_중인_안건이_있어도_종료된다() throws Exception {
        long meetingId = createMeeting();
        long otherMeetingId = createMeeting();
        changeAgendaStatus(meetingId, "WAITING");

        endMeeting(meetingId, hostId).andExpect(status().isOk());

        assertThat(findAgendas(meetingId)).extracting(agenda -> agenda.get("status")).containsExactly("WAITING");
        assertThat(findMeeting(otherMeetingId)).containsEntry("status", "IN_PROGRESS").containsEntry("e_date", null);
    }

    @Test
    void 종료된_회의는_조회와_삭제만_되고_재종료와_수정은_거절된다() throws Exception {
        long meetingId = createMeeting();
        changeAgendaStatus(meetingId, "COMPLETED");
        endMeeting(meetingId, hostId).andExpect(status().isOk());
        // 재종료가 종료 시각을 덮어쓰면 드러나도록 과거 시각으로 바꿔 둔다
        jdbcTemplate.update("update tb_meeting set e_date = ? where id = ?", NOW, meetingId);
        Map<String, Object> ended = findMeeting(meetingId);

        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.endedAt").value("2026-12-18T14:00:00+09:00"))
                .andExpect(jsonPath("$.data.currentAgenda").isEmpty());
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(HttpHeaders.AUTHORIZATION, bearer(teammateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetings[0].meetingId").value(meetingId))
                .andExpect(jsonPath("$.data.meetings[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.meetings[0].endedAt").value("2026-12-18T14:00:00+09:00"));

        endMeeting(meetingId, hostId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_ALREADY_COMPLETED"))
                .andExpect(jsonPath("$.message").value("이미 종료된 회의입니다."));
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_ALREADY_COMPLETED"))
                .andExpect(jsonPath("$.message").value("종료된 회의는 수정할 수 없습니다."));
        assertThat(findMeeting(meetingId)).isEqualTo(ended);

        mockMvc.perform(delete("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isOk());
        assertThat(findMeeting(meetingId)).containsEntry("status", "COMPLETED").containsEntry("e_date", NOW);
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isNotFound());
        endMeeting(meetingId, hostId)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEETING_NOT_FOUND"));
    }

    @Test
    void 진행_중인_회의도_종료하지_않고_삭제할_수_있다() throws Exception {
        long meetingId = createMeeting();

        mockMvc.perform(delete("/api/meetings/{meetingId}", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletedAt").isNotEmpty());

        assertThat(findMeeting(meetingId)).containsEntry("status", "IN_PROGRESS").containsEntry("e_date", null);
    }

    // 방장과 팀원 한 명이 참여하고 첫 안건이 진행 중인 회의
    private long createMeeting() throws Exception {
        String created = mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(hostId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "회의", "memberIds": [%d], "agenda": {"title": "안건"}}
                                """.formatted(teammateId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(created, "$.data.meetingId")).longValue();
    }

    private ResultActions endMeeting(long meetingId, Long memberId) throws Exception {
        return mockMvc.perform(post("/api/meetings/{meetingId}/end", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(memberId)));
    }

    // 안건 상태를 바꾸는 API가 아직 없어 이 회의의 안건만 DB에서 직접 바꾼다
    private void changeAgendaStatus(long meetingId, String status) {
        jdbcTemplate.update("update tb_agenda set status = ? where meeting_id = ?", status, meetingId);
    }

    private Map<String, Object> findMeeting(long meetingId) {
        return jdbcTemplate.queryForMap("select * from tb_meeting where id = ?", meetingId);
    }

    private List<Map<String, Object>> findAgendas(long meetingId) {
        return jdbcTemplate.queryForList("select * from tb_agenda where meeting_id = ? order by id", meetingId);
    }

    private List<Map<String, Object>> findMembers(long meetingId) {
        return jdbcTemplate.queryForList("select * from mp_meeting_member where meeting_id = ? order by member_id", meetingId);
    }

    private String bearer(Long memberId) {
        return "Bearer " + jwtTokenProvider.createAccessToken(memberId);
    }
}
