package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersRequest;
import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.event.MeetingMemberRemovedEvent;
import com.pubble.pubble_server.domain.meeting.exception.NotProjectMemberIncludedException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class MeetingMemberServiceTest {

    private static final Long PROJECT_ID = 10L;
    private static final Long MEETING_ID = 2L;
    private static final Long HOST_ID = 3L;
    private static final Long MEMBER_ID = 4L;
    private static final Long OUTSIDER_ID = 6L;
    private static final Long NEW_ID = 5L;
    private static final Long ANOTHER_NEW_ID = 8L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 14, 0, 0);

    @Mock
    private MeetingRepository meetingRepository;
    @Mock
    private MeetingMemberRepository meetingMemberRepository;
    @Mock
    private ProjectMemberRepository projectMemberRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private MeetingMemberService meetingMemberService;

    private Meeting meeting;

    // 권한 검사는 실제 MeetingAccessValidator를 쓰고, 그 안의 리포지토리만 mock으로 둔다
    @BeforeEach
    void setUp() {
        meetingMemberService = new MeetingMemberService(meetingRepository, meetingMemberRepository, projectMemberRepository,
                memberRepository, new MeetingAccessValidator(meetingMemberRepository), eventPublisher);
        Project project = withId(Project.create("프로젝트", NOW), PROJECT_ID);
        meeting = withId(Meeting.start(project, "회의", NOW), MEETING_ID);
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    private static Member member(Long id) {
        return withId(Member.create("m" + id + "@pubble.com", "회원" + id), id);
    }

    private void givenMeeting() {
        given(meetingRepository.findByIdAndDeletedAtIsNull(MEETING_ID)).willReturn(Optional.of(meeting));
    }

    private void givenNoMeeting() {
        given(meetingRepository.findByIdAndDeletedAtIsNull(MEETING_ID)).willReturn(Optional.empty());
    }

    private void givenHost() {
        given(meetingMemberRepository.findById(new MeetingMemberId(MEETING_ID, HOST_ID)))
                .willReturn(Optional.of(MeetingMember.host(meeting, member(HOST_ID), NOW)));
    }

    private void givenMember() {
        given(meetingMemberRepository.findById(new MeetingMemberId(MEETING_ID, MEMBER_ID)))
                .willReturn(Optional.of(MeetingMember.member(meeting, member(MEMBER_ID), NOW)));
    }

    private void givenOutsider() {
        given(meetingMemberRepository.findById(new MeetingMemberId(MEETING_ID, OUTSIDER_ID))).willReturn(Optional.empty());
    }

    private static void assertErrorCode(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(errorCode);
    }

    @Nested
    class 회의_멤버_목록 {

        @Test
        void 회의가_없거나_삭제됐으면_MEETING_NOT_FOUND() {
            givenNoMeeting();

            assertErrorCode(() -> meetingMemberService.getMeetingMembers(HOST_ID, MEETING_ID), ErrorCode.MEETING_NOT_FOUND);
        }

        @Test
        void 회의_멤버가_아니면_MEETING_ACCESS_DENIED() {
            givenMeeting();
            givenOutsider();

            assertErrorCode(() -> meetingMemberService.getMeetingMembers(OUTSIDER_ID, MEETING_ID), ErrorCode.MEETING_ACCESS_DENIED);
        }

        @Test
        void 조회한_순서대로_멤버를_반환하고_본인만_isMe가_true() {
            givenMeeting();
            givenMember();
            given(meetingMemberRepository.findAllWithMemberByMeetingId(MEETING_ID)).willReturn(List.of(
                    MeetingMember.host(meeting, member(HOST_ID), NOW),
                    MeetingMember.member(meeting, member(MEMBER_ID), NOW.plusMinutes(1))));

            MeetingMembersResponse response = meetingMemberService.getMeetingMembers(MEMBER_ID, MEETING_ID);

            assertThat(response.meetingId()).isEqualTo(MEETING_ID);
            assertThat(response.members()).extracting(MeetingMembersResponse.MemberItem::memberId).containsExactly(HOST_ID, MEMBER_ID);
            assertThat(response.members()).extracting(MeetingMembersResponse.MemberItem::isMe).containsExactly(false, true);
            assertThat(response.members()).extracting(MeetingMembersResponse.MemberItem::role)
                    .containsExactly(MeetingRole.HOST, MeetingRole.MEMBER);
            assertThat(response.members().get(0).name()).isEqualTo("회원3");
            assertThat(response.members().get(1).addedAt()).isEqualTo(NOW.plusMinutes(1));
        }
    }

    @Nested
    class 회의_멤버_추가 {

        private AddMeetingMembersRequest request(Long... memberIds) {
            return new AddMeetingMembersRequest(List.of(memberIds));
        }

        private void givenProjectMembers() {
            given(projectMemberRepository.findMemberIdsByProjectId(PROJECT_ID))
                    .willReturn(List.of(HOST_ID, MEMBER_ID, NEW_ID, ANOTHER_NEW_ID));
        }

        @Test
        void 회의가_없으면_MEETING_NOT_FOUND() {
            givenNoMeeting();

            assertErrorCode(() -> meetingMemberService.addMeetingMembers(HOST_ID, MEETING_ID, request(NEW_ID)),
                    ErrorCode.MEETING_NOT_FOUND);
        }

        @Test
        void 회의_멤버가_아니면_MEETING_ACCESS_DENIED() {
            givenMeeting();
            givenOutsider();

            assertErrorCode(() -> meetingMemberService.addMeetingMembers(OUTSIDER_ID, MEETING_ID, request(NEW_ID)),
                    ErrorCode.MEETING_ACCESS_DENIED);
            verify(meetingMemberRepository, never()).insertMemberIfAbsent(anyLong(), anyLong(), any());
        }

        @Test
        void 일반_멤버가_추가하면_MEETING_HOST_ONLY() {
            givenMeeting();
            givenMember();

            assertThatThrownBy(() -> meetingMemberService.addMeetingMembers(MEMBER_ID, MEETING_ID, request(NEW_ID)))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("회의 방장만 멤버를 추가할 수 있습니다.")
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.MEETING_HOST_ONLY);
            verify(meetingMemberRepository, never()).insertMemberIfAbsent(anyLong(), anyLong(), any());
        }

        @Test
        void 팀원이_아닌_회원이_있으면_NOT_PROJECT_MEMBER_INCLUDED이고_아무도_추가하지_않는다() {
            givenMeeting();
            givenHost();
            givenProjectMembers();

            assertThatThrownBy(() -> meetingMemberService.addMeetingMembers(HOST_ID, MEETING_ID, request(NEW_ID, 99L, 99L)))
                    .isInstanceOf(NotProjectMemberIncludedException.class)
                    .extracting(e -> ((BusinessException) e).getData())
                    .isEqualTo(new NotProjectMemberIncludedException.InvalidMemberIds(List.of(99L)));
            verify(meetingMemberRepository, never()).insertMemberIfAbsent(anyLong(), anyLong(), any());
        }

        @Test
        void 새_회원은_addedMembers에_이미_멤버인_회원은_alreadyMemberIds에_담는다() {
            givenMeeting();
            givenHost();
            givenProjectMembers();
            given(meetingMemberRepository.insertMemberIfAbsent(eq(MEETING_ID), eq(NEW_ID), any())).willReturn(1);
            given(meetingMemberRepository.insertMemberIfAbsent(eq(MEETING_ID), eq(MEMBER_ID), any())).willReturn(0);
            given(memberRepository.findAllById(List.of(NEW_ID))).willReturn(List.of(member(NEW_ID)));

            AddMeetingMembersResponse response =
                    meetingMemberService.addMeetingMembers(HOST_ID, MEETING_ID, request(NEW_ID, MEMBER_ID));

            assertThat(response.meetingId()).isEqualTo(MEETING_ID);
            assertThat(response.addedMembers()).singleElement().satisfies(added -> {
                assertThat(added.memberId()).isEqualTo(NEW_ID);
                assertThat(added.name()).isEqualTo("회원5");
                assertThat(added.role()).isEqualTo(MeetingRole.MEMBER);
                assertThat(added.addedAt()).isNotNull();
            });
            assertThat(response.alreadyMemberIds()).containsExactly(MEMBER_ID);
        }

        @Test
        void 중복_ID는_한_번만_추가를_시도한다() {
            givenMeeting();
            givenHost();
            givenProjectMembers();
            given(meetingMemberRepository.insertMemberIfAbsent(eq(MEETING_ID), eq(NEW_ID), any())).willReturn(1);
            given(memberRepository.findAllById(List.of(NEW_ID))).willReturn(List.of(member(NEW_ID)));

            AddMeetingMembersResponse response =
                    meetingMemberService.addMeetingMembers(HOST_ID, MEETING_ID, request(NEW_ID, NEW_ID));

            verify(meetingMemberRepository, times(1)).insertMemberIfAbsent(eq(MEETING_ID), eq(NEW_ID), any());
            assertThat(response.addedMembers()).hasSize(1);
        }

        @Test
        void 전원이_이미_멤버면_addedMembers는_빈_배열() {
            givenMeeting();
            givenHost();
            givenProjectMembers();
            given(meetingMemberRepository.insertMemberIfAbsent(eq(MEETING_ID), anyLong(), any())).willReturn(0);

            AddMeetingMembersResponse response =
                    meetingMemberService.addMeetingMembers(HOST_ID, MEETING_ID, request(MEMBER_ID, HOST_ID));

            assertThat(response.addedMembers()).isEmpty();
            assertThat(response.alreadyMemberIds()).containsExactly(HOST_ID, MEMBER_ID);
            verify(memberRepository, never()).findAllById(any());
        }
    }

    @Nested
    class 회의_멤버_내보내기 {

        @Test
        void 회의가_없으면_MEETING_NOT_FOUND() {
            givenNoMeeting();

            assertErrorCode(() -> meetingMemberService.removeMeetingMember(HOST_ID, MEETING_ID, MEMBER_ID),
                    ErrorCode.MEETING_NOT_FOUND);
        }

        @Test
        void 회의_멤버가_아니면_MEETING_ACCESS_DENIED() {
            givenMeeting();
            givenOutsider();

            assertErrorCode(() -> meetingMemberService.removeMeetingMember(OUTSIDER_ID, MEETING_ID, MEMBER_ID),
                    ErrorCode.MEETING_ACCESS_DENIED);
        }

        @Test
        void 일반_멤버가_내보내면_MEETING_HOST_ONLY() {
            givenMeeting();
            givenMember();

            assertThatThrownBy(() -> meetingMemberService.removeMeetingMember(MEMBER_ID, MEETING_ID, NEW_ID))
                    .hasMessage("회의 방장만 멤버를 내보낼 수 있습니다.")
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.MEETING_HOST_ONLY);
            verify(meetingMemberRepository, never()).deleteMember(anyLong(), anyLong(), any());
        }

        @Test
        void 방장이_자신을_내보내면_MEETING_HOST_CANNOT_BE_REMOVED() {
            givenMeeting();
            givenHost();

            assertErrorCode(() -> meetingMemberService.removeMeetingMember(HOST_ID, MEETING_ID, HOST_ID),
                    ErrorCode.MEETING_HOST_CANNOT_BE_REMOVED);
            verify(meetingMemberRepository, never()).deleteMember(anyLong(), anyLong(), any());
        }

        @Test
        void 대상이_회의_멤버가_아니면_MEETING_MEMBER_NOT_FOUND() {
            givenMeeting();
            givenHost();
            given(meetingMemberRepository.deleteMember(MEETING_ID, OUTSIDER_ID, MeetingRole.MEMBER)).willReturn(0);

            assertErrorCode(() -> meetingMemberService.removeMeetingMember(HOST_ID, MEETING_ID, OUTSIDER_ID),
                    ErrorCode.MEETING_MEMBER_NOT_FOUND);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void 방장은_일반_멤버를_내보낸다() {
            givenMeeting();
            givenHost();
            given(meetingMemberRepository.deleteMember(MEETING_ID, MEMBER_ID, MeetingRole.MEMBER)).willReturn(1);

            meetingMemberService.removeMeetingMember(HOST_ID, MEETING_ID, MEMBER_ID);

            verify(meetingMemberRepository).deleteMember(MEETING_ID, MEMBER_ID, MeetingRole.MEMBER);
            verify(eventPublisher).publishEvent(new MeetingMemberRemovedEvent(MEETING_ID, MEMBER_ID));
        }
    }

    @Nested
    class 회의_나가기 {

        @Test
        void 회의가_없으면_MEETING_NOT_FOUND() {
            givenNoMeeting();

            assertErrorCode(() -> meetingMemberService.leaveMeeting(MEMBER_ID, MEETING_ID), ErrorCode.MEETING_NOT_FOUND);
        }

        @Test
        void 회의_멤버가_아니면_MEETING_ACCESS_DENIED() {
            givenMeeting();
            givenOutsider();

            assertErrorCode(() -> meetingMemberService.leaveMeeting(OUTSIDER_ID, MEETING_ID), ErrorCode.MEETING_ACCESS_DENIED);
        }

        @Test
        void 방장이면_MEETING_HOST_CANNOT_LEAVE() {
            givenMeeting();
            givenHost();

            assertErrorCode(() -> meetingMemberService.leaveMeeting(HOST_ID, MEETING_ID), ErrorCode.MEETING_HOST_CANNOT_LEAVE);
            verify(meetingMemberRepository, never()).deleteMember(anyLong(), anyLong(), any());
        }

        @Test
        void 그사이_이미_나가서_삭제된_행이_없으면_MEETING_ACCESS_DENIED() {
            givenMeeting();
            givenMember();
            given(meetingMemberRepository.deleteMember(MEETING_ID, MEMBER_ID, MeetingRole.MEMBER)).willReturn(0);

            assertErrorCode(() -> meetingMemberService.leaveMeeting(MEMBER_ID, MEETING_ID), ErrorCode.MEETING_ACCESS_DENIED);
            verifyNoInteractions(eventPublisher);
        }

        @Test
        void 일반_멤버는_회의에서_나간다() {
            givenMeeting();
            givenMember();
            given(meetingMemberRepository.deleteMember(MEETING_ID, MEMBER_ID, MeetingRole.MEMBER)).willReturn(1);

            meetingMemberService.leaveMeeting(MEMBER_ID, MEETING_ID);

            verify(meetingMemberRepository).deleteMember(MEETING_ID, MEMBER_ID, MeetingRole.MEMBER);
            verify(eventPublisher).publishEvent(new MeetingMemberRemovedEvent(MEETING_ID, MEMBER_ID));
        }
    }

    @Nested
    class 프로젝트에서_빠진_회원의_회의_제거 {

        @Test
        void 조회한_순서대로_삭제하고_실제로_삭제한_회의만_이벤트를_발행한다() {
            given(meetingMemberRepository.findActiveMeetingIdsInProject(PROJECT_ID, MEMBER_ID, MeetingRole.MEMBER))
                    .willReturn(List.of(21L, 22L, 23L));
            given(meetingMemberRepository.deleteMember(21L, MEMBER_ID, MeetingRole.MEMBER)).willReturn(1);
            given(meetingMemberRepository.deleteMember(22L, MEMBER_ID, MeetingRole.MEMBER)).willReturn(0);
            given(meetingMemberRepository.deleteMember(23L, MEMBER_ID, MeetingRole.MEMBER)).willReturn(1);

            meetingMemberService.removeMemberFromProjectMeetings(PROJECT_ID, MEMBER_ID);

            InOrder inOrder = inOrder(meetingMemberRepository);
            inOrder.verify(meetingMemberRepository).deleteMember(21L, MEMBER_ID, MeetingRole.MEMBER);
            inOrder.verify(meetingMemberRepository).deleteMember(22L, MEMBER_ID, MeetingRole.MEMBER);
            inOrder.verify(meetingMemberRepository).deleteMember(23L, MEMBER_ID, MeetingRole.MEMBER);
            verify(eventPublisher).publishEvent(new MeetingMemberRemovedEvent(21L, MEMBER_ID));
            verify(eventPublisher).publishEvent(new MeetingMemberRemovedEvent(23L, MEMBER_ID));
            verifyNoMoreInteractions(eventPublisher);
        }
    }
}
