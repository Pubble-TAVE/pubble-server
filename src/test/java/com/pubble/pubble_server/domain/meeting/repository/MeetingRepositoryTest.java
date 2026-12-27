package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.agenda.repository.AgendaRepository;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MeetingRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 14, 0, 0);

    @Autowired
    private TestEntityManager em;
    @Autowired
    private MeetingRepository meetingRepository;
    @Autowired
    private MeetingMemberRepository meetingMemberRepository;
    @Autowired
    private AgendaRepository agendaRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Project project;
    private Member host;
    private Member other;

    @BeforeEach
    void setUp() {
        project = em.persist(Project.create("프로젝트", NOW));
        host = em.persist(Member.create("host@pubble.com", "방장"));
        other = em.persist(Member.create("other@pubble.com", "다른 팀원"));
    }

    private Meeting persistMeeting(Project target, String title) {
        return em.persist(Meeting.start(target, title, NOW));
    }

    // host가 방장인 회의
    private Meeting persistHostMeeting(Project target, String title) {
        Meeting meeting = persistMeeting(target, title);
        em.persist(MeetingMember.host(meeting, host, NOW));
        return meeting;
    }

    // other가 방장이고 host는 멤버가 아닌 회의
    private Meeting persistOthersMeeting(Project target, String title) {
        Meeting meeting = persistMeeting(target, title);
        em.persist(MeetingMember.host(meeting, other, NOW));
        return meeting;
    }

    @Test
    void 회의_목록은_삭제되지_않은_내_회의를_최신순으로_조회한다() {
        Meeting first = persistHostMeeting(project, "1회차");
        Meeting deleted = persistHostMeeting(project, "삭제된 회의");
        deleted.delete(NOW);
        Meeting third = persistHostMeeting(project, "3회차");
        persistHostMeeting(em.persist(Project.create("다른 프로젝트", NOW)), "다른 프로젝트 회의");
        em.flush();
        em.clear();

        List<Meeting> result = meetingRepository.findMeetingPage(project.getId(), host.getId(), null, PageRequest.of(0, 10));

        assertThat(result).extracting(Meeting::getId).containsExactly(third.getId(), first.getId());
    }

    @Test
    void 같은_프로젝트라도_내가_회의_멤버인_회의만_조회한다() {
        Meeting asHost = persistHostMeeting(project, "내가 방장");
        persistOthersMeeting(project, "다른 사람 회의");
        Meeting asMember = persistOthersMeeting(project, "내가 멤버");
        em.persist(MeetingMember.member(asMember, host, NOW));
        em.flush();
        em.clear();

        List<Meeting> result = meetingRepository.findMeetingPage(project.getId(), host.getId(), null, PageRequest.of(0, 10));

        assertThat(result).extracting(Meeting::getId).containsExactly(asMember.getId(), asHost.getId());
    }

    @Test
    void 커서가_있으면_커서보다_작은_ID만_size만큼_조회한다() {
        Meeting m1 = persistHostMeeting(project, "1");
        Meeting m2 = persistHostMeeting(project, "2");
        Meeting m3 = persistHostMeeting(project, "3");
        Meeting m4 = persistHostMeeting(project, "4");
        em.flush();
        em.clear();

        List<Meeting> result = meetingRepository.findMeetingPage(project.getId(), host.getId(), m4.getId(), PageRequest.of(0, 2));

        assertThat(result).extracting(Meeting::getId).containsExactly(m3.getId(), m2.getId());
        assertThat(result).extracting(Meeting::getId).doesNotContain(m1.getId(), m4.getId());
    }

    @Test
    void 커서를_써도_내가_멤버가_아닌_회의는_건너뛴다() {
        Meeting m1 = persistHostMeeting(project, "1");
        persistOthersMeeting(project, "2");
        Meeting m3 = persistHostMeeting(project, "3");
        em.flush();
        em.clear();

        List<Meeting> result = meetingRepository.findMeetingPage(project.getId(), host.getId(), m3.getId(), PageRequest.of(0, 1));

        assertThat(result).extracting(Meeting::getId).containsExactly(m1.getId());
    }

    @Test
    void 회의_멤버_테이블에_member_id_meeting_id_순서의_인덱스가_있다() {
        List<String> columns = jdbcTemplate.queryForList("""
                select column_name from information_schema.statistics
                where table_schema = database() and table_name = 'mp_meeting_member'
                  and index_name = 'idx_meeting_member_member_id'
                order by seq_in_index
                """, String.class);

        assertThat(columns).containsExactly("member_id", "meeting_id");
    }

    @Test
    void 삭제된_회의는_단건_조회되지_않는다() {
        Meeting meeting = persistMeeting(project, "회의");
        meeting.delete(NOW);
        em.flush();
        em.clear();

        assertThat(meetingRepository.findByIdAndDeletedAtIsNull(meeting.getId())).isEmpty();
    }

    @Test
    void 잠금_조회도_삭제된_회의는_제외한다() {
        Meeting active = persistMeeting(project, "회의");
        Meeting deleted = persistMeeting(project, "삭제된 회의");
        deleted.delete(NOW);
        em.flush();
        em.clear();

        assertThat(meetingRepository.findActiveByIdForUpdate(active.getId())).isPresent();
        assertThat(meetingRepository.findActiveByIdForUpdate(deleted.getId())).isEmpty();
    }

    @Test
    void 진행_중_안건_존재_여부는_해당_회의의_IN_PROGRESS_안건만_본다() {
        Meeting active = persistMeeting(project, "진행 중 안건");
        Meeting waiting = persistMeeting(project, "대기 안건만");
        Meeting completed = persistMeeting(project, "완료 안건만");
        em.persist(Agenda.startFirst(active, "안건", NOW));
        persistAgenda(waiting, AgendaStatus.WAITING);
        persistAgenda(completed, AgendaStatus.COMPLETED);
        em.flush();
        em.clear();

        assertThat(agendaRepository.existsByMeeting_IdAndStatus(active.getId(), AgendaStatus.IN_PROGRESS)).isTrue();
        assertThat(agendaRepository.existsByMeeting_IdAndStatus(waiting.getId(), AgendaStatus.IN_PROGRESS)).isFalse();
        assertThat(agendaRepository.existsByMeeting_IdAndStatus(completed.getId(), AgendaStatus.IN_PROGRESS)).isFalse();
    }

    // 안건을 대기·완료 상태로 만드는 기능이 아직 없어 상태를 직접 넣는다
    private void persistAgenda(Meeting meeting, AgendaStatus status) {
        Agenda agenda = Agenda.startFirst(meeting, "안건", NOW);
        ReflectionTestUtils.setField(agenda, "status", status);
        em.persist(agenda);
    }

    @Test
    void 여러_회의의_진행_중_안건과_방장을_한_번에_조회한다() {
        Meeting m1 = persistMeeting(project, "1");
        Meeting m2 = persistMeeting(project, "2");
        Agenda a1 = em.persist(Agenda.startFirst(m1, "안건1", NOW));
        em.persist(Agenda.startFirst(m2, "안건2", NOW));
        em.persist(MeetingMember.host(m1, host, NOW));
        em.persist(MeetingMember.host(m2, host, NOW));
        em.flush();
        em.clear();

        List<Agenda> agendas = agendaRepository.findByMeeting_IdInAndStatus(List.of(m1.getId()), AgendaStatus.IN_PROGRESS);
        List<MeetingMember> hosts = meetingMemberRepository.findByIdMeetingIdInAndRole(List.of(m1.getId(), m2.getId()), MeetingRole.HOST);

        assertThat(agendas).extracting(Agenda::getId).containsExactly(a1.getId());
        assertThat(hosts).extracting(MeetingMember::getMeetingId).containsExactlyInAnyOrder(m1.getId(), m2.getId());
        assertThat(hosts).extracting(MeetingMember::getMemberId).containsOnly(host.getId());
    }

    @Test
    void 시간은_초_단위_DATETIME으로_저장되고_상태는_MySQL_ENUM으로_매핑된다() {
        String createdType = jdbcTemplate.queryForObject(
                "select column_type from information_schema.columns where table_name = 'tb_meeting' and column_name = 'c_date'", String.class);
        String statusType = jdbcTemplate.queryForObject(
                "select column_type from information_schema.columns where table_name = 'tb_meeting' and column_name = 'status'", String.class);

        assertThat(createdType).isEqualTo("datetime");
        // Hibernate는 ENUM 값을 알파벳순으로 생성한다 (ERD와 순서만 다르고 값은 같음)
        assertThat(statusType).startsWith("enum(").contains("'IN_PROGRESS'", "'COMPLETED'");
    }
}
