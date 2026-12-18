package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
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
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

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
