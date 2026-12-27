package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.agenda.repository.AgendaRepository;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.DeleteMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.EndMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingDetailResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingListResponse;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;
import com.pubble.pubble_server.domain.meeting.exception.NotProjectMemberIncludedException;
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
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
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
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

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
    private Member other;

    // 권한 검사는 실제 MeetingAccessValidator를 쓰고, 그 안의 리포지토리만 mock으로 둔다
    @BeforeEach
    void setUp() {
        meetingService = new MeetingService(projectRepository, projectMemberRepository, memberRepository,
                meetingRepository, meetingMemberRepository, agendaRepository,
                new MeetingAccessValidator(meetingMemberRepository));
        project = withId(Project.create("프로젝트", NOW), PROJECT_ID);
        host = withId(Member.create("host@pubble.com", "방장"), HOST_ID);
        other = withId(Member.create("other@pubble.com", "팀원"), OTHER_ID);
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

    private void givenMeetingMember(Long meetingId, Long memberId, MeetingMember meetingMember) {
        given(meetingMemberRepository.findById(new MeetingMemberId(meetingId, memberId)))
                .willReturn(Optional.ofNullable(meetingMember));
    }

    private static void assertErrorCode(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(errorCode);
    }

    @Nested
    class 회의_생성 {

        private static final Long THIRD_ID = 9L;

        private final CreateMeetingRequest request = request(null);

        private CreateMeetingRequest request(List<Long> memberIds) {
            return new CreateMeetingRequest("12월 2주차 정기 회의", memberIds, new CreateMeetingRequest.FirstAgenda("MVP 기능 범위 확정"));
        }

        // 프로젝트 팀원: 방장(3), 팀원(4), 팀원(9)
        private void givenCreatableProject() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.of(project));
            givenProjectMember(HOST_ID, true);
            given(projectMemberRepository.findMemberIdsByProjectId(PROJECT_ID)).willReturn(List.of(HOST_ID, OTHER_ID, THIRD_ID));
        }

        private void givenSavesSucceed() {
            given(memberRepository.getReferenceById(anyLong()))
                    .willAnswer(inv -> withId(Member.create("m@pubble.com", "회원"), inv.getArgument(0)));
            given(meetingRepository.save(any(Meeting.class))).willAnswer(inv -> withId(inv.getArgument(0), 12L));
            given(meetingMemberRepository.save(any(MeetingMember.class))).willAnswer(inv -> inv.getArgument(0));
            given(agendaRepository.save(any(Agenda.class))).willAnswer(inv -> withId(inv.getArgument(0), 45L));
        }

        @SuppressWarnings("unchecked")
        private List<MeetingMember> savedMembers() {
            ArgumentCaptor<List<MeetingMember>> captor = ArgumentCaptor.forClass(List.class);
            verify(meetingMemberRepository).saveAll(captor.capture());
            return captor.getValue();
        }

        @Test
        void memberIds를_생략하면_프로젝트_팀원_전원이_회의_멤버가_되고_요청자만_HOST() {
            givenCreatableProject();
            givenSavesSucceed();

            CreateMeetingResponse response = meetingService.createMeeting(HOST_ID, PROJECT_ID, request(null));

            assertThat(savedMembers()).extracting(MeetingMember::getMemberId).containsExactly(OTHER_ID, THIRD_ID);
            assertThat(savedMembers()).extracting(MeetingMember::getRole).containsOnly(MeetingRole.MEMBER);
            assertThat(response.memberCount()).isEqualTo(3);
        }

        @Test
        void 요청자가_memberIds에_있거나_중복_ID가_있어도_한_번씩만_저장한다() {
            givenCreatableProject();
            givenSavesSucceed();

            CreateMeetingResponse response =
                    meetingService.createMeeting(HOST_ID, PROJECT_ID, request(List.of(OTHER_ID, HOST_ID, OTHER_ID)));

            ArgumentCaptor<MeetingMember> hostCaptor = ArgumentCaptor.forClass(MeetingMember.class);
            verify(meetingMemberRepository).save(hostCaptor.capture());
            assertThat(hostCaptor.getValue().getMemberId()).isEqualTo(HOST_ID);
            assertThat(hostCaptor.getValue().getRole()).isEqualTo(MeetingRole.HOST);
            assertThat(savedMembers()).extracting(MeetingMember::getMemberId).containsExactly(OTHER_ID);
            assertThat(response.memberCount()).isEqualTo(2);
        }

        @Test
        void memberIds가_빈_배열이면_요청자만_회의_멤버가_된다() {
            givenCreatableProject();
            givenSavesSucceed();

            CreateMeetingResponse response = meetingService.createMeeting(HOST_ID, PROJECT_ID, request(List.of()));

            assertThat(savedMembers()).isEmpty();
            assertThat(response.memberCount()).isEqualTo(1);
        }

        @Test
        void 팀원이_아닌_ID가_있으면_NOT_PROJECT_MEMBER_INCLUDED이고_아무것도_저장하지_않는다() {
            givenCreatableProject();

            assertThatThrownBy(() -> meetingService.createMeeting(HOST_ID, PROJECT_ID, request(List.of(OTHER_ID, 12L, 13L, 12L))))
                    .isInstanceOf(NotProjectMemberIncludedException.class)
                    .extracting(e -> ((BusinessException) e).getErrorCode(), e -> ((BusinessException) e).getData())
                    .containsExactly(ErrorCode.NOT_PROJECT_MEMBER_INCLUDED,
                            new NotProjectMemberIncludedException.InvalidMemberIds(List.of(12L, 13L)));
            verify(meetingRepository, never()).save(any());
            verify(meetingMemberRepository, never()).save(any());
            verify(meetingMemberRepository, never()).saveAll(any());
            verify(agendaRepository, never()).save(any());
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

    @Nested
    class 회의_목록_조회 {

        @Test
        void 프로젝트가_없으면_PROJECT_NOT_FOUND() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.empty());

            assertErrorCode(() -> meetingService.getMeetings(HOST_ID, PROJECT_ID, null, 20), ErrorCode.PROJECT_NOT_FOUND);
        }

        @Test
        void 프로젝트_멤버가_아니면_PROJECT_ACCESS_DENIED() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.of(project));
            givenProjectMember(OTHER_ID, false);

            assertErrorCode(() -> meetingService.getMeetings(OTHER_ID, PROJECT_ID, null, 20), ErrorCode.PROJECT_ACCESS_DENIED);
        }

        @Test
        void size보다_하나_더_조회되면_hasNext와_nextCursor를_채운다() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.of(project));
            givenProjectMember(HOST_ID, true);
            Meeting m3 = meeting(3L);
            Meeting m2 = meeting(2L);
            Meeting m1 = meeting(1L);
            given(meetingRepository.findMeetingPage(eq(PROJECT_ID), eq(HOST_ID), eq(null), any(Pageable.class)))
                    .willReturn(List.of(m3, m2, m1));
            Agenda current = withId(Agenda.startFirst(m3, "진행 중 안건", NOW), 5L);
            given(agendaRepository.findByMeeting_IdInAndStatus(List.of(3L, 2L), AgendaStatus.IN_PROGRESS))
                    .willReturn(List.of(current));
            given(meetingMemberRepository.findByIdMeetingIdInAndRole(List.of(3L, 2L), MeetingRole.HOST))
                    .willReturn(List.of(MeetingMember.host(m3, host, NOW), MeetingMember.host(m2, host, NOW)));

            MeetingListResponse response = meetingService.getMeetings(HOST_ID, PROJECT_ID, null, 2);

            assertThat(response.meetings()).extracting(MeetingListResponse.MeetingSummary::meetingId).containsExactly(3L, 2L);
            assertThat(response.hasNext()).isTrue();
            assertThat(response.nextCursor()).isEqualTo(2L);
            assertThat(response.meetings().get(0).currentAgenda().agendaId()).isEqualTo(5L);
            assertThat(response.meetings().get(1).currentAgenda()).isNull();
            assertThat(response.meetings()).extracting(MeetingListResponse.MeetingSummary::hostMemberId).containsOnly(HOST_ID);
        }

        @Test
        void 마지막_페이지면_hasNext는_false이고_nextCursor는_null() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.of(project));
            givenProjectMember(HOST_ID, true);
            given(meetingRepository.findMeetingPage(eq(PROJECT_ID), eq(HOST_ID), eq(5L), any(Pageable.class)))
                    .willReturn(List.of(meeting(4L)));
            given(agendaRepository.findByMeeting_IdInAndStatus(anyCollection(), eq(AgendaStatus.IN_PROGRESS))).willReturn(List.of());
            given(meetingMemberRepository.findByIdMeetingIdInAndRole(anyCollection(), eq(MeetingRole.HOST))).willReturn(List.of());

            MeetingListResponse response = meetingService.getMeetings(HOST_ID, PROJECT_ID, 5L, 20);

            assertThat(response.meetings()).hasSize(1);
            assertThat(response.hasNext()).isFalse();
            assertThat(response.nextCursor()).isNull();
        }

        @Test
        void 회의가_없으면_빈_목록을_반환한다() {
            given(projectRepository.findByIdAndDeletedAtIsNull(PROJECT_ID)).willReturn(Optional.of(project));
            givenProjectMember(HOST_ID, true);
            given(meetingRepository.findMeetingPage(eq(PROJECT_ID), eq(HOST_ID), eq(null), any(Pageable.class))).willReturn(List.of());

            MeetingListResponse response = meetingService.getMeetings(HOST_ID, PROJECT_ID, null, 20);

            assertThat(response.meetings()).isEmpty();
            assertThat(response.hasNext()).isFalse();
            assertThat(response.nextCursor()).isNull();
        }
    }

    @Nested
    class 회의_조회 {

        @Test
        void 회의가_없거나_삭제됐으면_MEETING_NOT_FOUND() {
            given(meetingRepository.findByIdAndDeletedAtIsNull(MEETING_ID)).willReturn(Optional.empty());

            assertErrorCode(() -> meetingService.getMeeting(HOST_ID, MEETING_ID), ErrorCode.MEETING_NOT_FOUND);
        }

        @Test
        void 같은_프로젝트_팀원이어도_회의_멤버가_아니면_MEETING_ACCESS_DENIED() {
            given(meetingRepository.findByIdAndDeletedAtIsNull(MEETING_ID)).willReturn(Optional.of(meeting(MEETING_ID)));
            givenMeetingMember(MEETING_ID, OTHER_ID, null);

            assertErrorCode(() -> meetingService.getMeeting(OTHER_ID, MEETING_ID), ErrorCode.MEETING_ACCESS_DENIED);
            verify(projectMemberRepository, never()).existsById(any());
        }

        @Test
        void 방장이_조회하면_myRole은_HOST이고_진행_중_안건을_포함한다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findByIdAndDeletedAtIsNull(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));
            given(meetingMemberRepository.findFirstByIdMeetingIdAndRole(MEETING_ID, MeetingRole.HOST))
                    .willReturn(Optional.of(MeetingMember.host(meeting, host, NOW)));
            given(agendaRepository.findFirstByMeeting_IdAndStatusOrderByIdAsc(MEETING_ID, AgendaStatus.IN_PROGRESS))
                    .willReturn(Optional.of(withId(Agenda.startFirst(meeting, "안건", NOW), 5L)));

            MeetingDetailResponse response = meetingService.getMeeting(HOST_ID, MEETING_ID);

            assertThat(response.myRole()).isEqualTo(MeetingRole.HOST);
            assertThat(response.hostMemberId()).isEqualTo(HOST_ID);
            assertThat(response.projectId()).isEqualTo(PROJECT_ID);
            assertThat(response.lastReadMessageId()).isNull();
            assertThat(response.endedAt()).isNull();
            assertThat(response.currentAgenda().agendaId()).isEqualTo(5L);
        }

        @Test
        void 일반_회의_멤버가_조회하면_myRole은_MEMBER이고_안건이_없으면_null() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findByIdAndDeletedAtIsNull(MEETING_ID)).willReturn(Optional.of(meeting));
            MeetingMember me = MeetingMember.member(meeting, other, NOW);
            ReflectionTestUtils.setField(me, "lastReadMessageId", 77L);
            givenMeetingMember(MEETING_ID, OTHER_ID, me);
            given(meetingMemberRepository.findFirstByIdMeetingIdAndRole(MEETING_ID, MeetingRole.HOST))
                    .willReturn(Optional.of(MeetingMember.host(meeting, host, NOW)));
            given(agendaRepository.findFirstByMeeting_IdAndStatusOrderByIdAsc(MEETING_ID, AgendaStatus.IN_PROGRESS))
                    .willReturn(Optional.empty());

            MeetingDetailResponse response = meetingService.getMeeting(OTHER_ID, MEETING_ID);

            assertThat(response.myRole()).isEqualTo(MeetingRole.MEMBER);
            assertThat(response.hostMemberId()).isEqualTo(HOST_ID);
            assertThat(response.lastReadMessageId()).isEqualTo(77L);
            assertThat(response.currentAgenda()).isNull();
        }
    }

    @Nested
    class 회의_수정 {

        private final UpdateMeetingRequest request = new UpdateMeetingRequest("수정된 회의");

        @Test
        void 수정할_필드가_없으면_회의_조회_전에_NO_FIELDS_TO_UPDATE() {
            assertErrorCode(() -> meetingService.updateMeeting(HOST_ID, MEETING_ID, new UpdateMeetingRequest(null)),
                    ErrorCode.NO_FIELDS_TO_UPDATE);
            verify(meetingRepository, never()).findActiveByIdForUpdate(any());
        }

        @Test
        void 회의가_없거나_삭제됐으면_MEETING_NOT_FOUND() {
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.empty());

            assertErrorCode(() -> meetingService.updateMeeting(HOST_ID, MEETING_ID, request), ErrorCode.MEETING_NOT_FOUND);
        }

        @Test
        void 회의_멤버가_아니면_MEETING_ACCESS_DENIED() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, OTHER_ID, null);

            assertErrorCode(() -> meetingService.updateMeeting(OTHER_ID, MEETING_ID, request), ErrorCode.MEETING_ACCESS_DENIED);
            assertThat(meeting.getTitle()).isEqualTo("회의 2");
        }

        @Test
        void 일반_회의_멤버면_MEETING_HOST_ONLY() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, OTHER_ID, MeetingMember.member(meeting, other, NOW));

            assertThatThrownBy(() -> meetingService.updateMeeting(OTHER_ID, MEETING_ID, request))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("회의 방장만 수정할 수 있습니다.")
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.MEETING_HOST_ONLY);
            assertThat(meeting.getTitle()).isEqualTo("회의 2");
        }

        @Test
        void 종료된_회의면_방장이어도_MEETING_ALREADY_COMPLETED() {
            Meeting meeting = meeting(MEETING_ID);
            ReflectionTestUtils.setField(meeting, "status", MeetingStatus.COMPLETED);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));

            assertErrorCode(() -> meetingService.updateMeeting(HOST_ID, MEETING_ID, request), ErrorCode.MEETING_ALREADY_COMPLETED);
            assertThat(meeting.getTitle()).isEqualTo("회의 2");
        }

        @Test
        void 방장은_진행_중인_회의의_이름을_바꾸고_수정_시각을_기록한다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));

            UpdateMeetingResponse response = meetingService.updateMeeting(HOST_ID, MEETING_ID, request);

            assertThat(meeting.getTitle()).isEqualTo("수정된 회의");
            assertThat(response.title()).isEqualTo("수정된 회의");
            assertThat(response.hostMemberId()).isEqualTo(HOST_ID);
            assertThat(response.updatedAt()).isNotNull();
        }
    }

    @Nested
    class 회의_종료 {

        private void givenActiveAgenda(boolean exists) {
            given(agendaRepository.existsByMeeting_IdAndStatus(MEETING_ID, AgendaStatus.IN_PROGRESS)).willReturn(exists);
        }

        @Test
        void 회의가_없거나_삭제됐으면_MEETING_NOT_FOUND() {
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.empty());

            assertErrorCode(() -> meetingService.endMeeting(HOST_ID, MEETING_ID), ErrorCode.MEETING_NOT_FOUND);
            verifyNoInteractions(meetingMemberRepository, agendaRepository);
        }

        @Test
        void 회의_멤버가_아니면_MEETING_ACCESS_DENIED이고_안건을_조회하지_않는다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, OTHER_ID, null);

            assertErrorCode(() -> meetingService.endMeeting(OTHER_ID, MEETING_ID), ErrorCode.MEETING_ACCESS_DENIED);
            assertNotEnded(meeting);
            verifyNoInteractions(agendaRepository);
        }

        @Test
        void 일반_회의_멤버면_종료용_MEETING_HOST_ONLY이고_안건을_조회하지_않는다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, OTHER_ID, MeetingMember.member(meeting, other, NOW));

            assertThatThrownBy(() -> meetingService.endMeeting(OTHER_ID, MEETING_ID))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("회의 방장만 종료할 수 있습니다.")
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.MEETING_HOST_ONLY);
            assertNotEnded(meeting);
            verifyNoInteractions(agendaRepository);
        }

        @Test
        void 이미_종료된_회의면_MEETING_ALREADY_COMPLETED이고_종료_시각이_유지된다() {
            Meeting meeting = meeting(MEETING_ID);
            meeting.end(false, NOW);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));

            assertErrorCode(() -> meetingService.endMeeting(HOST_ID, MEETING_ID), ErrorCode.MEETING_ALREADY_COMPLETED);
            assertThat(meeting.getEndedAt()).isEqualTo(NOW);
        }

        @Test
        void 진행_중인_안건이_있으면_MEETING_HAS_ACTIVE_AGENDA이고_종료되지_않는다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));
            givenActiveAgenda(true);

            assertErrorCode(() -> meetingService.endMeeting(HOST_ID, MEETING_ID), ErrorCode.MEETING_HAS_ACTIVE_AGENDA);
            assertNotEnded(meeting);
        }

        @Test
        void 방장이고_진행_중인_안건이_없으면_종료하고_결과를_반환한다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));
            givenActiveAgenda(false);

            EndMeetingResponse response = meetingService.endMeeting(HOST_ID, MEETING_ID);

            assertThat(meeting.getStatus()).isEqualTo(MeetingStatus.COMPLETED);
            assertThat(meeting.getEndedAt()).isNotNull();
            assertThat(response.meetingId()).isEqualTo(MEETING_ID);
            assertThat(response.status()).isEqualTo(MeetingStatus.COMPLETED);
            assertThat(response.endedAt()).isEqualTo(meeting.getEndedAt());
        }

        // 잠금 조회보다 먼저 다른 조회를 하면 MySQL이 예전 안건 상태를 읽을 수 있다
        @Test
        void 회의_잠금_조회를_가장_먼저_한다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));
            givenActiveAgenda(false);

            meetingService.endMeeting(HOST_ID, MEETING_ID);

            InOrder order = inOrder(meetingRepository, meetingMemberRepository, agendaRepository);
            order.verify(meetingRepository).findActiveByIdForUpdate(MEETING_ID);
            order.verify(meetingMemberRepository).findById(new MeetingMemberId(MEETING_ID, HOST_ID));
            order.verify(agendaRepository).existsByMeeting_IdAndStatus(MEETING_ID, AgendaStatus.IN_PROGRESS);
            verify(meetingRepository, never()).findByIdAndDeletedAtIsNull(any());
        }

        private void assertNotEnded(Meeting meeting) {
            assertThat(meeting.getStatus()).isEqualTo(MeetingStatus.IN_PROGRESS);
            assertThat(meeting.getEndedAt()).isNull();
        }
    }

    @Nested
    class 회의_삭제 {

        @Test
        void 회의가_없거나_이미_삭제됐으면_MEETING_NOT_FOUND() {
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.empty());

            assertErrorCode(() -> meetingService.deleteMeeting(HOST_ID, MEETING_ID), ErrorCode.MEETING_NOT_FOUND);
        }

        @Test
        void 회의_멤버가_아니면_MEETING_ACCESS_DENIED이고_삭제되지_않는다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, OTHER_ID, null);

            assertErrorCode(() -> meetingService.deleteMeeting(OTHER_ID, MEETING_ID), ErrorCode.MEETING_ACCESS_DENIED);
            assertThat(meeting.getDeletedAt()).isNull();
        }

        @Test
        void 일반_회의_멤버면_MEETING_HOST_ONLY이고_삭제되지_않는다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, OTHER_ID, MeetingMember.member(meeting, other, NOW));

            assertThatThrownBy(() -> meetingService.deleteMeeting(OTHER_ID, MEETING_ID))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("회의 방장만 삭제할 수 있습니다.")
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.MEETING_HOST_ONLY);
            assertThat(meeting.getDeletedAt()).isNull();
        }

        @Test
        void 방장이면_삭제_시각을_기록한다() {
            Meeting meeting = meeting(MEETING_ID);
            given(meetingRepository.findActiveByIdForUpdate(MEETING_ID)).willReturn(Optional.of(meeting));
            givenMeetingMember(MEETING_ID, HOST_ID, MeetingMember.host(meeting, host, NOW));

            DeleteMeetingResponse response = meetingService.deleteMeeting(HOST_ID, MEETING_ID);

            assertThat(meeting.getDeletedAt()).isNotNull();
            assertThat(response.meetingId()).isEqualTo(MEETING_ID);
            assertThat(response.deletedAt()).isEqualTo(meeting.getDeletedAt());
        }
    }
}
