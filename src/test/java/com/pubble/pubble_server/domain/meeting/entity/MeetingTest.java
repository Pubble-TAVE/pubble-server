package com.pubble.pubble_server.domain.meeting.entity;

import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MeetingTest {

    private static final LocalDateTime STARTED_AT = LocalDateTime.of(2026, 12, 23, 14, 0, 0);
    private static final LocalDateTime UPDATED_AT = LocalDateTime.of(2026, 12, 23, 14, 30, 0);
    private static final LocalDateTime ENDED_AT = LocalDateTime.of(2026, 12, 23, 15, 0, 0);
    private static final LocalDateTime LATER = LocalDateTime.of(2026, 12, 23, 16, 0, 0);

    private Meeting meeting;

    @BeforeEach
    void setUp() {
        meeting = Meeting.start(Project.create("프로젝트", STARTED_AT), "회의", STARTED_AT);
    }

    private static void assertBusinessException(Runnable call, ErrorCode errorCode, String message) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .hasMessage(message)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(errorCode);
    }

    @Test
    void 진행_중인_안건이_없으면_종료되고_종료_시각을_기록한다() {
        meeting.end(false, ENDED_AT);

        assertThat(meeting.getStatus()).isEqualTo(MeetingStatus.COMPLETED);
        assertThat(meeting.getEndedAt()).isEqualTo(ENDED_AT);
    }

    @Test
    void 종료해도_제목과_시작_수정_삭제_시각은_바뀌지_않는다() {
        meeting.changeTitle("수정된 회의", UPDATED_AT);

        meeting.end(false, ENDED_AT);

        assertThat(meeting.getStatus()).isEqualTo(MeetingStatus.COMPLETED);
        assertThat(meeting.getTitle()).isEqualTo("수정된 회의");
        assertThat(meeting.getCreatedAt()).isEqualTo(STARTED_AT);
        assertThat(meeting.getUpdatedAt()).isEqualTo(UPDATED_AT);
        assertThat(meeting.getDeletedAt()).isNull();
    }

    @Test
    void 진행_중인_안건이_있으면_MEETING_HAS_ACTIVE_AGENDA이고_상태가_유지된다() {
        assertBusinessException(() -> meeting.end(true, ENDED_AT),
                ErrorCode.MEETING_HAS_ACTIVE_AGENDA, "진행 중인 안건을 먼저 종료해 주세요.");

        assertThat(meeting.getStatus()).isEqualTo(MeetingStatus.IN_PROGRESS);
        assertThat(meeting.getEndedAt()).isNull();
    }

    @Test
    void 이미_종료된_회의면_MEETING_ALREADY_COMPLETED이고_최초_종료_시각이_유지된다() {
        meeting.end(false, ENDED_AT);

        assertBusinessException(() -> meeting.end(false, LATER),
                ErrorCode.MEETING_ALREADY_COMPLETED, "이미 종료된 회의입니다.");

        assertThat(meeting.getStatus()).isEqualTo(MeetingStatus.COMPLETED);
        assertThat(meeting.getEndedAt()).isEqualTo(ENDED_AT);
    }

    @Test
    void 이미_종료됐고_진행_중인_안건도_있으면_MEETING_ALREADY_COMPLETED가_우선한다() {
        meeting.end(false, ENDED_AT);

        assertBusinessException(() -> meeting.end(true, LATER),
                ErrorCode.MEETING_ALREADY_COMPLETED, "이미 종료된 회의입니다.");

        assertThat(meeting.getEndedAt()).isEqualTo(ENDED_AT);
    }

    @Test
    void 종료된_회의의_제목_수정은_기존_수정용_메시지로_거절한다() {
        meeting.end(false, ENDED_AT);

        assertBusinessException(() -> meeting.changeTitle("바꾼 이름", LATER),
                ErrorCode.MEETING_ALREADY_COMPLETED, "종료된 회의는 수정할 수 없습니다.");

        assertThat(meeting.getTitle()).isEqualTo("회의");
        assertThat(meeting.getUpdatedAt()).isNull();
    }

    @Test
    void 종료된_회의도_삭제할_수_있고_종료_상태가_유지된다() {
        meeting.end(false, ENDED_AT);

        meeting.delete(LATER);

        assertThat(meeting.getDeletedAt()).isEqualTo(LATER);
        assertThat(meeting.getStatus()).isEqualTo(MeetingStatus.COMPLETED);
        assertThat(meeting.getEndedAt()).isEqualTo(ENDED_AT);
    }
}
