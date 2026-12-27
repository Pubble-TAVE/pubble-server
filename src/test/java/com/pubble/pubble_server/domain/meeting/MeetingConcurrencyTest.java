package com.pubble.pubble_server.domain.meeting;

import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.EndMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.service.MeetingService;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// 실제 MySQL에서 같은 회의를 종료·수정·삭제하는 요청이 겹칠 때 종료 상태가 유실되지 않는지 검증
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MeetingConcurrencyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 14, 0, 0);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MeetingService meetingService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectMemberRepository projectMemberRepository;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private MySQLContainer<?> mysqlContainer;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private JdbcTemplate rootJdbcTemplate;
    private Long hostId;
    private Long meetingId;

    // 안건 종료 API가 없어 첫 안건의 상태만 DB에서 직접 바꿔 종료할 수 있는 회의를 만든다
    @BeforeEach
    void setUp() {
        // 잠금 대기 정보(performance_schema)는 일반 테스트 계정으로 볼 수 없어 root로 조회한다
        rootJdbcTemplate = new JdbcTemplate(new DriverManagerDataSource(
                mysqlContainer.getJdbcUrl(), "root", mysqlContainer.getPassword()));

        Project project = projectRepository.save(Project.create("프로젝트", NOW));
        Member host = memberRepository.save(Member.create("lock+" + project.getId() + "@pubble.com", "방장"));
        projectMemberRepository.save(ProjectMember.create(project, host, ProjectMemberRole.LEADER, NOW));
        hostId = host.getId();
        meetingId = meetingService.createMeeting(hostId, project.getId(),
                new CreateMeetingRequest("회의", List.of(), new CreateMeetingRequest.FirstAgenda("안건"))).meetingId();
        jdbcTemplate.update("update tb_agenda set status = 'COMPLETED' where meeting_id = ?", meetingId);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    void 동시에_종료하면_먼저_잠근_요청만_성공하고_종료_시각은_한_번만_기록된다() throws Exception {
        Overlap<EndMeetingResponse, EndMeetingResponse> result = overlap(
                () -> meetingService.endMeeting(hostId, meetingId),
                () -> meetingService.endMeeting(hostId, meetingId));

        assertErrorCode(result.secondError(), ErrorCode.MEETING_ALREADY_COMPLETED);
        MeetingRow row = findRow();
        assertThat(row.status()).isEqualTo("COMPLETED");
        assertThat(row.endedAt()).isEqualTo(result.first().endedAt());
    }

    @Test
    void 종료_중에_들어온_제목_수정은_거절되고_종료_상태가_유지된다() throws Exception {
        Overlap<EndMeetingResponse, ?> result = overlap(
                () -> meetingService.endMeeting(hostId, meetingId),
                () -> meetingService.updateMeeting(hostId, meetingId, new UpdateMeetingRequest("바꾼 이름")));

        assertErrorCode(result.secondError(), ErrorCode.MEETING_ALREADY_COMPLETED);
        MeetingRow row = findRow();
        assertThat(row.status()).isEqualTo("COMPLETED");
        assertThat(row.endedAt()).isEqualTo(result.first().endedAt());
        assertThat(row.title()).isEqualTo("회의");
        assertThat(row.updatedAt()).isNull();
    }

    @Test
    void 제목_수정_중에_들어온_종료는_바뀐_회의를_기준으로_성공하고_제목과_두_시각이_모두_남는다() throws Exception {
        Overlap<UpdateMeetingResponse, EndMeetingResponse> result = overlap(
                () -> meetingService.updateMeeting(hostId, meetingId, new UpdateMeetingRequest("바꾼 이름")),
                () -> meetingService.endMeeting(hostId, meetingId));

        assertThat(result.secondError()).isNull();
        MeetingRow row = findRow();
        assertThat(row.title()).isEqualTo("바꾼 이름");
        assertThat(row.updatedAt()).isEqualTo(result.first().updatedAt());
        assertThat(row.status()).isEqualTo("COMPLETED");
        assertThat(row.endedAt()).isEqualTo(result.second().endedAt());
    }

    // 잠금 순서를 정하지 않고 실제 API로 동시에 호출해도 한 요청만 성공해야 한다
    @Test
    void API로_동시에_종료해도_200과_409가_하나씩이다() throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        Callable<Integer> request = () -> {
            barrier.await(5, TimeUnit.SECONDS);
            return mockMvc.perform(post("/api/meetings/{meetingId}/end", meetingId).header(HttpHeaders.AUTHORIZATION, bearer(hostId)))
                    .andReturn().getResponse().getStatus();
        };
        Future<Integer> first = executor.submit(request);
        Future<Integer> second = executor.submit(request);

        assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(findRow().status()).isEqualTo("COMPLETED");
        assertThat(findRow().endedAt()).isNotNull();
    }

    @Test
    void 종료_중에_들어온_삭제는_성공하고_종료_상태와_시각이_유지된다() throws Exception {
        Overlap<EndMeetingResponse, ?> result = overlap(
                () -> meetingService.endMeeting(hostId, meetingId),
                () -> meetingService.deleteMeeting(hostId, meetingId));

        assertThat(result.secondError()).isNull();
        MeetingRow row = findRow();
        assertThat(row.deletedAt()).isNotNull();
        assertThat(row.status()).isEqualTo("COMPLETED");
        assertThat(row.endedAt()).isEqualTo(result.first().endedAt());
    }

    @Test
    void 삭제_중에_들어온_종료는_MEETING_NOT_FOUND이고_삭제가_유지된다() throws Exception {
        Overlap<?, EndMeetingResponse> result = overlap(
                () -> meetingService.deleteMeeting(hostId, meetingId),
                () -> meetingService.endMeeting(hostId, meetingId));

        assertErrorCode(result.secondError(), ErrorCode.MEETING_NOT_FOUND);
        MeetingRow row = findRow();
        assertThat(row.deletedAt()).isNotNull();
        assertThat(row.status()).isEqualTo("IN_PROGRESS");
        assertThat(row.endedAt()).isNull();
    }

    // 두 요청을 겹치게 실행: first가 커밋 직전에 멈춘 사이 second를 시작하고,
    // second가 이 회의 행의 잠금을 기다리는 것을 MySQL에서 확인한 뒤 first를 커밋한다
    private <A, B> Overlap<A, B> overlap(Callable<A> first, Callable<B> second) throws Exception {
        CountDownLatch firstHolding = new CountDownLatch(1);
        CountDownLatch commitFirst = new CountDownLatch(1);
        Future<A> firstFuture = executor.submit(() -> transactionTemplate.execute(status -> {
            try {
                A result = first.call();
                entityManager.flush();
                firstHolding.countDown();
                assertThat(commitFirst.await(10, TimeUnit.SECONDS)).isTrue();
                return result;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }));
        try {
            assertThat(firstHolding.await(10, TimeUnit.SECONDS)).as("첫 요청이 회의를 변경함").isTrue();
            Future<Outcome<B>> secondFuture = executor.submit(() -> {
                try {
                    return new Outcome<>(second.call(), null);
                } catch (BusinessException e) {
                    return new Outcome<>(null, e);
                }
            });
            await("두 번째 요청의 회의 행 잠금 대기").atMost(Duration.ofSeconds(5)).until(this::isWaitingForMeetingRow);
            commitFirst.countDown();

            A firstResult = firstFuture.get(10, TimeUnit.SECONDS);
            Outcome<B> secondOutcome = secondFuture.get(10, TimeUnit.SECONDS);
            return new Overlap<>(firstResult, secondOutcome.result(), secondOutcome.error());
        } finally {
            commitFirst.countDown();
        }
    }

    private boolean isWaitingForMeetingRow() {
        Integer waiting = rootJdbcTemplate.queryForObject("""
                select count(*) from performance_schema.data_lock_waits w
                join performance_schema.data_locks l on l.engine_lock_id = w.requesting_engine_lock_id
                where l.object_name = 'tb_meeting' and l.lock_data = ?
                """, Integer.class, String.valueOf(meetingId));
        return waiting != null && waiting > 0;
    }

    private MeetingRow findRow() {
        return jdbcTemplate.queryForObject("select title, status, u_date, e_date, d_date from tb_meeting where id = ?",
                (rs, rowNum) -> new MeetingRow(rs.getString("title"), rs.getString("status"),
                        rs.getObject("u_date", LocalDateTime.class), rs.getObject("e_date", LocalDateTime.class),
                        rs.getObject("d_date", LocalDateTime.class)),
                meetingId);
    }

    private static void assertErrorCode(BusinessException error, ErrorCode errorCode) {
        assertThat(error).as("두 번째 요청은 거절돼야 함").isNotNull();
        assertThat(error.getErrorCode()).isEqualTo(errorCode);
    }

    private record Outcome<T>(T result, BusinessException error) {
    }

    private record Overlap<A, B>(A first, B second, BusinessException secondError) {
    }

    private record MeetingRow(String title, String status, LocalDateTime updatedAt, LocalDateTime endedAt, LocalDateTime deletedAt) {
    }

    private String bearer(Long memberId) {
        return "Bearer " + jwtTokenProvider.createAccessToken(memberId);
    }
}
