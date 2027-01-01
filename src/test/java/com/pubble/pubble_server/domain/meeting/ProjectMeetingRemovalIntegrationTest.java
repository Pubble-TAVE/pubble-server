package com.pubble.pubble_server.domain.meeting;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.event.MeetingMemberRemovedEvent;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.meeting.service.MeetingMemberService;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 프로젝트에서 빠진 회원을 그 프로젝트의 회의에서 제거하는 내부 메서드를 실제 MySQL에서 검증
@SpringBootTest(properties = "websocket.allowed-origins=http://localhost:[*]")
@Import(TestcontainersConfiguration.class)
@RecordApplicationEvents
class ProjectMeetingRemovalIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 14, 0, 0);

    @Autowired
    private MeetingMemberService meetingMemberService;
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
    private TransactionTemplate transactionTemplate;
    @Autowired
    private ApplicationEvents events;

    private Project project;
    private Member member;
    private Member other;

    @BeforeEach
    void setUp() {
        project = projectRepository.save(Project.create("프로젝트", NOW));
        member = saveMember();
        other = saveMember();
    }

    @Test
    void 진행_중이거나_종료된_회의의_일반_멤버_행만_삭제한다() {
        Meeting inProgress = saveMeeting(project, other, member);
        Meeting ended = saveMeeting(project, other, member);
        ended.end(false, NOW);
        meetingRepository.save(ended);
        Meeting deleted = saveMeeting(project, other, member);
        deleted.delete(NOW);
        meetingRepository.save(deleted);
        Meeting hosted = saveMeeting(project, member, other);
        Meeting otherProject = saveMeeting(projectRepository.save(Project.create("다른 프로젝트", NOW)), other, member);

        remove();

        assertThat(isMember(inProgress, member)).isFalse();
        assertThat(isMember(ended, member)).isFalse();
        assertThat(isMember(deleted, member)).isTrue();
        assertThat(isMember(hosted, member)).isTrue();
        assertThat(isMember(otherProject, member)).isTrue();
        assertThat(isMember(inProgress, other)).isTrue();
        assertThat(isMember(hosted, other)).isTrue();
        assertThat(events.stream(MeetingMemberRemovedEvent.class)).containsExactly(
                new MeetingMemberRemovedEvent(inProgress.getId(), member.getId()),
                new MeetingMemberRemovedEvent(ended.getId(), member.getId()));
    }

    @Test
    void 참여한_회의가_없으면_아무_일도_없다() {
        saveMeeting(project, other);

        remove();

        assertThat(events.stream(MeetingMemberRemovedEvent.class)).isEmpty();
    }

    // 먼저 조회한 트랜잭션에는 그사이 커밋된 나가기가 보이지 않아, 이미 빠진 회의도 대상으로 조회된다
    @Test
    void 그사이_이미_나간_회의는_건너뛴다() {
        Meeting left = saveMeeting(project, other, member);
        Meeting remaining = saveMeeting(project, other, member);

        transactionTemplate.executeWithoutResult(status -> {
            assertThat(isMember(left, member)).isTrue();
            CompletableFuture.runAsync(() -> meetingMemberService.leaveMeeting(member.getId(), left.getId()))
                    .orTimeout(10, TimeUnit.SECONDS).join();
            meetingMemberService.removeMemberFromProjectMeetings(project.getId(), member.getId());
        });

        assertThat(isMember(left, member)).isFalse();
        assertThat(isMember(remaining, member)).isFalse();
        // 나가기가 발행한 이벤트는 다른 스레드라 여기에 잡히지 않는다
        assertThat(events.stream(MeetingMemberRemovedEvent.class))
                .containsExactly(new MeetingMemberRemovedEvent(remaining.getId(), member.getId()));
    }

    // 회의 멤버 삭제 쿼리가 영속성 컨텍스트를 비우므로, 먼저 반영하지 않으면 호출한 쪽의 팀원 삭제가 사라진다
    @Test
    void 호출한_쪽이_먼저_한_팀원_삭제도_함께_커밋된다() {
        projectMemberRepository.save(ProjectMember.create(project, member, ProjectMemberRole.MEMBER, NOW));
        Meeting meeting = saveMeeting(project, other, member);
        ProjectMemberId id = new ProjectMemberId(project.getId(), member.getId());

        transactionTemplate.executeWithoutResult(status -> {
            projectMemberRepository.deleteById(id);
            meetingMemberService.removeMemberFromProjectMeetings(project.getId(), member.getId());
        });

        assertThat(isMember(meeting, member)).isFalse();
        assertThat(projectMemberRepository.existsById(id)).isFalse();
    }

    @Test
    void 호출한_쪽의_트랜잭션이_없으면_실행하지_않는다() {
        Meeting meeting = saveMeeting(project, other, member);

        assertThatThrownBy(() -> meetingMemberService.removeMemberFromProjectMeetings(project.getId(), member.getId()))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThat(isMember(meeting, member)).isTrue();
    }

    private void remove() {
        transactionTemplate.executeWithoutResult(status ->
                meetingMemberService.removeMemberFromProjectMeetings(project.getId(), member.getId()));
    }

    private boolean isMember(Meeting meeting, Member target) {
        return meetingMemberRepository.existsById(new MeetingMemberId(meeting.getId(), target.getId()));
    }

    private Member saveMember() {
        return memberRepository.save(Member.create(UUID.randomUUID() + "@pubble.com", "encoded-password", "퍼블이"));
    }

    private Meeting saveMeeting(Project target, Member host, Member... members) {
        Meeting meeting = meetingRepository.save(Meeting.start(target, "회의", NOW));
        meetingMemberRepository.save(MeetingMember.host(meeting, host, NOW));
        for (Member each : members) {
            meetingMemberRepository.save(MeetingMember.member(meeting, each, NOW));
        }
        return meeting;
    }
}
