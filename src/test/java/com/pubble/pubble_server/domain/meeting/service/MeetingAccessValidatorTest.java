package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostOnlyException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class MeetingAccessValidatorTest {

    private static final Long MEETING_ID = 2L;
    private static final Long HOST_ID = 3L;
    private static final Long MEMBER_ID = 4L;
    private static final Long OUTSIDER_ID = 5L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 14, 0, 0);

    @Mock
    private MeetingMemberRepository meetingMemberRepository;

    @InjectMocks
    private MeetingAccessValidator meetingAccessValidator;

    private Meeting meeting;

    @BeforeEach
    void setUp() {
        Project project = withId(Project.create("프로젝트", NOW), 10L);
        meeting = withId(Meeting.start(project, "회의", NOW), MEETING_ID);
    }

    private static <T> T withId(T entity, Long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    private Member member(Long id) {
        return withId(Member.create("m" + id + "@pubble.com", "회원" + id), id);
    }

    private void givenMeetingMember(Long memberId, MeetingMember meetingMember) {
        given(meetingMemberRepository.findById(new MeetingMemberId(MEETING_ID, memberId)))
                .willReturn(Optional.ofNullable(meetingMember));
    }

    private static void assertErrorCode(Runnable call, ErrorCode errorCode) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(errorCode);
    }

    @Test
    void 회의_멤버는_validateMember를_통과하고_자신의_행을_받는다() {
        MeetingMember me = MeetingMember.member(meeting, member(MEMBER_ID), NOW);
        givenMeetingMember(MEMBER_ID, me);

        MeetingMember result = meetingAccessValidator.validateMember(MEETING_ID, MEMBER_ID);

        assertThat(result).isSameAs(me);
        assertThat(result.getRole()).isEqualTo(MeetingRole.MEMBER);
    }

    @Test
    void 방장은_validateHost를_통과한다() {
        MeetingMember host = MeetingMember.host(meeting, member(HOST_ID), NOW);
        givenMeetingMember(HOST_ID, host);

        MeetingMember result = meetingAccessValidator.validateHost(MEETING_ID, HOST_ID, MeetingHostOnlyException::forUpdate);

        assertThat(result).isSameAs(host);
    }

    @Test
    void 회의_멤버_행이_없으면_validateMember는_MEETING_ACCESS_DENIED() {
        givenMeetingMember(OUTSIDER_ID, null);

        assertErrorCode(() -> meetingAccessValidator.validateMember(MEETING_ID, OUTSIDER_ID),
                ErrorCode.MEETING_ACCESS_DENIED);
    }

    @Test
    void 회의_멤버_행이_없으면_validateHost도_방장_검사보다_먼저_MEETING_ACCESS_DENIED() {
        givenMeetingMember(OUTSIDER_ID, null);

        assertErrorCode(() -> meetingAccessValidator.validateHost(MEETING_ID, OUTSIDER_ID, MeetingHostOnlyException::forUpdate),
                ErrorCode.MEETING_ACCESS_DENIED);
    }

    @Test
    void 일반_멤버가_validateHost를_호출하면_전달한_MEETING_HOST_ONLY_예외를_던진다() {
        givenMeetingMember(MEMBER_ID, MeetingMember.member(meeting, member(MEMBER_ID), NOW));

        assertThatThrownBy(() -> meetingAccessValidator.validateHost(MEETING_ID, MEMBER_ID, MeetingHostOnlyException::forDelete))
                .isInstanceOf(MeetingHostOnlyException.class)
                .hasMessage("회의 방장만 삭제할 수 있습니다.")
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.MEETING_HOST_ONLY);
    }
}
