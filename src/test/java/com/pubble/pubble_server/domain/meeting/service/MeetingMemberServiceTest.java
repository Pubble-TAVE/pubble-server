package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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

    private MeetingMemberService meetingMemberService;

    private Meeting meeting;

    // 권한 검사는 실제 MeetingAccessValidator를 쓰고, 그 안의 리포지토리만 mock으로 둔다
    @BeforeEach
    void setUp() {
        meetingMemberService = new MeetingMemberService(meetingRepository, meetingMemberRepository,
                new MeetingAccessValidator(meetingMemberRepository));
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
}
