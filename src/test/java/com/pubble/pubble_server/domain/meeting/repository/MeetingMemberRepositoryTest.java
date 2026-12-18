package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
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

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// 회의 멤버 커스텀 쿼리(정렬 조회, INSERT IGNORE, 역할 조건 삭제)를 실제 MySQL에서 검증
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MeetingMemberRepositoryTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 14, 0, 0);

    @Autowired
    private TestEntityManager em;
    @Autowired
    private MeetingMemberRepository meetingMemberRepository;

    private Meeting meeting;
    private Member host;

    @BeforeEach
    void setUp() {
        Project project = em.persist(Project.create("프로젝트", NOW));
        meeting = em.persist(Meeting.start(project, "회의", NOW));
        host = em.persist(Member.create("host@pubble.com", "방장"));
    }

    private Member persistMember(String name) {
        return em.persist(Member.create(name + "@pubble.com", name));
    }

    @Test
    void 멤버_목록은_방장_먼저_추가된_순_같으면_회원_ID_순이고_이름을_함께_가져온다() {
        Member late = persistMember("늦게");
        Member sameTimeA = persistMember("같은시각A");
        Member sameTimeB = persistMember("같은시각B");
        em.persist(MeetingMember.member(meeting, late, NOW.plusMinutes(5)));
        em.persist(MeetingMember.member(meeting, sameTimeB, NOW.plusMinutes(1)));
        em.persist(MeetingMember.member(meeting, sameTimeA, NOW.plusMinutes(1)));
        em.persist(MeetingMember.host(meeting, host, NOW.plusMinutes(10)));
        em.flush();
        em.clear();

        List<MeetingMember> members = meetingMemberRepository.findAllWithMemberByMeetingId(meeting.getId());

        assertThat(members).extracting(MeetingMember::getMemberId)
                .containsExactly(host.getId(), sameTimeA.getId(), sameTimeB.getId(), late.getId());
        assertThat(members.get(0).getMember().getName()).isEqualTo("방장");
    }

    @Test
    void INSERT_IGNORE는_새_행이면_1_이미_있으면_0을_반환하고_기존_행을_바꾸지_않는다() {
        Member newbie = persistMember("신규");
        em.persist(MeetingMember.host(meeting, host, NOW));
        em.flush();

        int first = meetingMemberRepository.insertMemberIfAbsent(meeting.getId(), newbie.getId(), NOW);
        int second = meetingMemberRepository.insertMemberIfAbsent(meeting.getId(), newbie.getId(), NOW.plusMinutes(1));
        int hostAgain = meetingMemberRepository.insertMemberIfAbsent(meeting.getId(), host.getId(), NOW.plusMinutes(1));
        em.clear();

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        assertThat(hostAgain).isZero();
        MeetingMember inserted = meetingMemberRepository.findById(new MeetingMemberId(meeting.getId(), newbie.getId())).orElseThrow();
        assertThat(inserted.getRole()).isEqualTo(MeetingRole.MEMBER);
        assertThat(inserted.getCreatedAt()).isEqualTo(NOW);
        assertThat(meetingMemberRepository.findById(new MeetingMemberId(meeting.getId(), host.getId())).orElseThrow().getRole())
                .isEqualTo(MeetingRole.HOST);
    }

    @Test
    void 역할_조건_삭제는_MEMBER_행만_지우고_방장_행과_없는_행은_0() {
        Member member = persistMember("멤버");
        em.persist(MeetingMember.host(meeting, host, NOW));
        em.persist(MeetingMember.member(meeting, member, NOW));
        em.flush();

        assertThat(meetingMemberRepository.deleteMember(meeting.getId(), host.getId(), MeetingRole.MEMBER)).isZero();
        assertThat(meetingMemberRepository.deleteMember(meeting.getId(), member.getId(), MeetingRole.MEMBER)).isEqualTo(1);
        assertThat(meetingMemberRepository.deleteMember(meeting.getId(), member.getId(), MeetingRole.MEMBER)).isZero();

        assertThat(meetingMemberRepository.existsById(new MeetingMemberId(meeting.getId(), host.getId()))).isTrue();
        assertThat(meetingMemberRepository.existsById(new MeetingMemberId(meeting.getId(), member.getId()))).isFalse();
    }
}
