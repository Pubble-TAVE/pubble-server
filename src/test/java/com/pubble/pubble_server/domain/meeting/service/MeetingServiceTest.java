package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.agenda.repository.AgendaRepository;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class MeetingServiceTest {

    private static final Long PROJECT_ID = 10L;
    private static final Long HOST_ID = 3L;
    private static final Long OTHER_ID = 4L;
    private static final Long MEETING_ID = 2L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 14, 0, 0);

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectMemberRepository projectMemberRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private MeetingRepository meetingRepository;
    @Mock
    private MeetingMemberRepository meetingMemberRepository;
    @Mock
    private AgendaRepository agendaRepository;

    private MeetingService meetingService;

    private Project project;
    private Member host;

    @BeforeEach
    void setUp() {
        meetingService = new MeetingService(projectRepository, projectMemberRepository, memberRepository,
                meetingRepository, meetingMemberRepository, agendaRepository);
        project = withId(Project.create("프로젝트", NOW), PROJECT_ID);
        host = withId(Member.create("host@pubble.com", "방장"), HOST_ID);
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    private Meeting meeting(Long id) {
        return withId(Meeting.start(project, "회의 " + id, NOW), id);
    }

    private void givenProjectMember(Long memberId, boolean member) {
        given(projectMemberRepository.existsById(new ProjectMemberId(PROJECT_ID, memberId))).willReturn(member);
    }

    private static void assertErrorCode(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(errorCode);
    }

    @Nested
    class 회의_생성 {

        private final CreateMeetingRequest request =
                new CreateMeetingRequest("12월 2주차 정기 회의", new CreateMeetingRequest.FirstAgenda("MVP 기능 범위 확정"));

        private void givenCreatableProject() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.of(project));
            givenProjectMember(HOST_ID, true);
        }

        private void givenSavesSucceed() {
            given(memberRepository.getReferenceById(HOST_ID)).willReturn(host);
            given(meetingRepository.save(any(Meeting.class))).willAnswer(inv -> withId(inv.getArgument(0), 12L));
            given(meetingMemberRepository.save(any(MeetingMember.class))).willAnswer(inv -> inv.getArgument(0));
            given(agendaRepository.save(any(Agenda.class))).willAnswer(inv -> withId(inv.getArgument(0), 45L));
        }

        @Test
        void 프로젝트가_없거나_삭제됐으면_PROJECT_NOT_FOUND() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.empty());

            assertErrorCode(() -> meetingService.createMeeting(HOST_ID, PROJECT_ID, request), ErrorCode.PROJECT_NOT_FOUND);
            verify(meetingRepository, never()).save(any());
        }

        @Test
        void 프로젝트_멤버가_아니면_PROJECT_ACCESS_DENIED() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.of(project));
            givenProjectMember(OTHER_ID, false);

            assertErrorCode(() -> meetingService.createMeeting(OTHER_ID, PROJECT_ID, request), ErrorCode.PROJECT_ACCESS_DENIED);
            verify(meetingRepository, never()).save(any());
        }

        @Test
        void 회의와_방장과_첫_안건을_진행_중으로_함께_저장한다() {
            givenCreatableProject();
            givenSavesSucceed();

            CreateMeetingResponse response = meetingService.createMeeting(HOST_ID, PROJECT_ID, request);

            ArgumentCaptor<MeetingMember> hostCaptor = ArgumentCaptor.forClass(MeetingMember.class);
            verify(meetingMemberRepository).save(hostCaptor.capture());
            assertThat(hostCaptor.getValue().getRole()).isEqualTo(MeetingRole.HOST);
            assertThat(hostCaptor.getValue().getMemberId()).isEqualTo(HOST_ID);

            ArgumentCaptor<Agenda> agendaCaptor = ArgumentCaptor.forClass(Agenda.class);
            verify(agendaRepository).save(agendaCaptor.capture());
            assertThat(agendaCaptor.getValue().getSortOrder()).isEqualTo(1);

            assertThat(response.meetingId()).isEqualTo(12L);
            assertThat(response.projectId()).isEqualTo(PROJECT_ID);
            assertThat(response.title()).isEqualTo("12월 2주차 정기 회의");
            assertThat(response.hostMemberId()).isEqualTo(HOST_ID);
            assertThat(response.status()).isEqualTo(MeetingStatus.IN_PROGRESS);
            assertThat(response.startedAt()).isNotNull();
            assertThat(response.agenda().agendaId()).isEqualTo(45L);
            assertThat(response.agenda().title()).isEqualTo("MVP 기능 범위 확정");
            assertThat(response.agenda().status()).isEqualTo(AgendaStatus.IN_PROGRESS);
        }
    }
}
