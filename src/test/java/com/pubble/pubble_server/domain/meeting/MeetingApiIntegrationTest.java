package com.pubble.pubble_server.domain.meeting;

import com.jayway.jsonpath.JsonPath;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 실제 MySQL(Testcontainers)에서 회의 API 전체 흐름 검증: 생성 → 목록 → 조회 → 수정 → 삭제
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MeetingApiIntegrationTest {

    private static final String MEMBER_HEADER = "X-Member-Id";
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
                        .header(MEMBER_HEADER, hostId)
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
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(MEMBER_HEADER, teammateId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetings[0].meetingId").value(meetingId))
                .andExpect(jsonPath("$.data.meetings[0].hostMemberId").value(hostId))
                .andExpect(jsonPath("$.data.meetings[0].currentAgenda.title").value("MVP 기능 범위 확정"))
                .andExpect(jsonPath("$.data.hasNext").value(false));

        // 회의 멤버가 아닌 팀원의 목록에는 이 회의가 없다 (빈 목록 200)
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(MEMBER_HEADER, bystanderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetings").isEmpty())
                .andExpect(jsonPath("$.data.hasNext").value(false));

        // 프로젝트 밖 사람은 목록·조회 불가
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(MEMBER_HEADER, outsiderId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PROJECT_ACCESS_DENIED"));
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(MEMBER_HEADER, outsiderId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));

        // 같은 프로젝트 팀원이어도 회의 멤버가 아니면 조회·수정 불가
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(MEMBER_HEADER, bystanderId))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(MEMBER_HEADER, bystanderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_ACCESS_DENIED"));

        // 조회: 저장된 시각이 생성 응답과 같다 (초 단위 저장)
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(MEMBER_HEADER, teammateId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.data.startedAt").value(startedAt))
                .andExpect(jsonPath("$.data.currentAgenda.title").value("MVP 기능 범위 확정"));

        // 수정: 일반 회의 멤버면 403 MEETING_HOST_ONLY, 방장이면 성공
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(MEMBER_HEADER, teammateId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_ONLY"));
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(MEMBER_HEADER, hostId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"바꾼 이름\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("바꾼 이름"))
                .andExpect(jsonPath("$.data.updatedAt").isNotEmpty());

        // 종료된 회의는 수정 불가 (회의 종료 API가 없어 DB 상태를 직접 바꿔 확인)
        jdbcTemplate.update("update tb_meeting set status = 'COMPLETED' where id = ?", meetingId);
        mockMvc.perform(patch("/api/meetings/{meetingId}", meetingId)
                        .header(MEMBER_HEADER, hostId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"또 바꾼 이름\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_ALREADY_COMPLETED"));

        // 삭제: 행은 남고 이후 조회·재삭제는 404, 목록에서도 빠진다
        mockMvc.perform(delete("/api/meetings/{meetingId}", meetingId).header(MEMBER_HEADER, hostId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEETING_DELETE_SUCCESS"))
                .andExpect(jsonPath("$.data.deletedAt").isNotEmpty());
        assertThat(jdbcTemplate.queryForObject("select count(*) from tb_meeting where id = ?", Integer.class, meetingId))
                .isEqualTo(1);
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(MEMBER_HEADER, hostId))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/meetings/{meetingId}", meetingId).header(MEMBER_HEADER, hostId))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/projects/{projectId}/meetings", projectId).header(MEMBER_HEADER, hostId))
                .andExpect(jsonPath("$.data.meetings").isEmpty());
    }

    @Test
    void memberIds를_생략하면_프로젝트_팀원_전원이_회의_멤버가_된다() throws Exception {
        String created = mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(MEMBER_HEADER, hostId)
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
        mockMvc.perform(get("/api/meetings/{meetingId}", meetingId).header(MEMBER_HEADER, bystanderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myRole").value("MEMBER"));
    }

    @Test
    void 팀원이_아닌_회원을_지정하면_400이고_회의는_저장되지_않는다() throws Exception {
        mockMvc.perform(post("/api/projects/{projectId}/meetings", projectId)
                        .header(MEMBER_HEADER, hostId)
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
                        .header(MEMBER_HEADER, hostId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"회의\", \"agenda\": {\"title\": \"안건\"}}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PROJECT_NOT_FOUND"));
    }
}
