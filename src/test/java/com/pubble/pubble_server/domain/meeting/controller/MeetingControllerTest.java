package com.pubble.pubble_server.domain.meeting.controller;

import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.EndMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingListResponse;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;
import com.pubble.pubble_server.domain.meeting.exception.MeetingAccessDeniedException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingAlreadyCompletedException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHasActiveAgendaException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostOnlyException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingNotFoundException;
import com.pubble.pubble_server.domain.meeting.exception.NotProjectMemberIncludedException;
import com.pubble.pubble_server.domain.meeting.service.MeetingService;
import com.pubble.pubble_server.global.config.JacksonConfig;
import com.pubble.pubble_server.global.config.SecurityConfig;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.NoFieldsToUpdateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MeetingController.class)
@Import({SecurityConfig.class, JacksonConfig.class})
class MeetingControllerTest {

    private static final String MEMBER_HEADER = "X-Member-Id";
    private static final LocalDateTime STARTED_AT = LocalDateTime.of(2026, 12, 15, 18, 0, 0);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MeetingService meetingService;

    @Test
    void 회의_생성_성공시_201과_성공_코드를_반환한다() throws Exception {
        given(meetingService.createMeeting(eq(7L), eq(3L), any(CreateMeetingRequest.class)))
                .willReturn(new CreateMeetingResponse(12L, 3L, "12월 2주차 정기 회의", 7L, MeetingStatus.IN_PROGRESS, 3, STARTED_AT,
                        new CreateMeetingResponse.AgendaResponse(45L, "MVP 기능 범위 확정", AgendaStatus.IN_PROGRESS, STARTED_AT)));

        mockMvc.perform(post("/api/projects/3/meetings")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "12월 2주차 정기 회의", "memberIds": [5, 8], "agenda": {"title": "MVP 기능 범위 확정"}}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("MEETING_CREATE_SUCCESS"))
                .andExpect(jsonPath("$.message").value("회의가 생성되었습니다."))
                .andExpect(jsonPath("$.data.meetingId").value(12))
                .andExpect(jsonPath("$.data.hostMemberId").value(7))
                .andExpect(jsonPath("$.data.memberCount").value(3))
                .andExpect(jsonPath("$.data.startedAt").value("2026-12-15T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.agenda.agendaId").value(45))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void 회의_생성_memberIds에_null_원소가_있으면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(post("/api/projects/3/meetings")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "회의", "memberIds": [5, null], "agenda": {"title": "안건"}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.errors[0].field").value(startsWith("memberIds[1]")))
                .andExpect(jsonPath("$.errors[0].reason").value("회원 ID는 비어 있을 수 없습니다."));
        verifyNoInteractions(meetingService);
    }

    @Test
    void 팀원이_아닌_회원이_있으면_400_NOT_PROJECT_MEMBER_INCLUDED와_invalidMemberIds를_data에_담는다() throws Exception {
        given(meetingService.createMeeting(eq(7L), eq(3L), any(CreateMeetingRequest.class)))
                .willThrow(new NotProjectMemberIncludedException(List.of(12L)));

        mockMvc.perform(post("/api/projects/3/meetings")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "회의", "memberIds": [5, 12], "agenda": {"title": "안건"}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("NOT_PROJECT_MEMBER_INCLUDED"))
                .andExpect(jsonPath("$.message").value("프로젝트 팀원이 아닌 회원이 포함되어 있습니다."))
                .andExpect(jsonPath("$.data.invalidMemberIds").value(contains(12)))
                .andExpect(jsonPath("$.errors").doesNotExist());
    }

    @Test
    void 회의_생성_입력이_비면_400_INVALID_REQUEST와_필드별_errors를_반환한다() throws Exception {
        mockMvc.perform(post("/api/projects/3/meetings")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": " ", "agenda": {"title": ""}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("title", "agenda.title")));
        verifyNoInteractions(meetingService);
    }

    @Test
    void 회의_이름이_50자를_넘으면_400() throws Exception {
        mockMvc.perform(post("/api/projects/3/meetings")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"%s\", \"agenda\": {\"title\": \"안건\"}}".formatted("가".repeat(51))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("title"))
                .andExpect(jsonPath("$.errors[0].reason").value("회의 이름은 50자 이하여야 합니다."));
    }

    @Test
    void 회의_이름이_정확히_50자면_통과한다() throws Exception {
        mockMvc.perform(post("/api/projects/3/meetings")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"%s\", \"agenda\": {\"title\": \"안건\"}}".formatted("가".repeat(50))))
                .andExpect(status().isCreated());
    }

    @Test
    void 요청자_헤더가_없으면_입력_검증보다_먼저_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(post("/api/projects/3/meetings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(meetingService);
    }

    @Test
    void 요청자_헤더가_숫자가_아니면_401() throws Exception {
        mockMvc.perform(get("/api/meetings/2").header(MEMBER_HEADER, "abc"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void 회의_목록은_null_필드도_그대로_포함한다() throws Exception {
        given(meetingService.getMeetings(7L, 3L, null, 20)).willReturn(new MeetingListResponse(
                List.of(new MeetingListResponse.MeetingSummary(1L, "회의", MeetingStatus.COMPLETED, 7L, STARTED_AT, null, null, null)),
                false, null));

        mockMvc.perform(get("/api/projects/3/meetings").header(MEMBER_HEADER, "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEETING_LIST_READ_SUCCESS"))
                .andExpect(jsonPath("$.data.meetings[0].endedAt").value((Object) null))
                .andExpect(jsonPath("$.data.meetings[0].currentAgenda").value((Object) null))
                .andExpect(jsonPath("$.data.meetings[0].unreadCount").value((Object) null))
                .andExpect(jsonPath("$.data.hasNext").value(false))
                .andExpect(jsonPath("$.data.nextCursor").value((Object) null));
    }

    @Test
    void 회의_목록_size가_범위를_벗어나면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(get("/api/projects/3/meetings").param("size", "51").header(MEMBER_HEADER, "7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.errors").doesNotExist());
        mockMvc.perform(get("/api/projects/3/meetings").param("size", "0").header(MEMBER_HEADER, "7"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(meetingService);
    }

    @Test
    void 경로_ID가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(get("/api/meetings/abc").header(MEMBER_HEADER, "7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 없는_회의를_조회하면_404_MEETING_NOT_FOUND() throws Exception {
        given(meetingService.getMeeting(7L, 99L)).willThrow(new MeetingNotFoundException());

        mockMvc.perform(get("/api/meetings/99").header(MEMBER_HEADER, "7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("MEETING_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("회의를 찾을 수 없습니다."))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void 회의_수정_이름이_빈_값이면_400과_errors() throws Exception {
        mockMvc.perform(patch("/api/meetings/2")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.errors[0].field").value("title"))
                .andExpect(jsonPath("$.errors[0].reason").value("회의 이름은 비어 있을 수 없습니다."));
    }

    @Test
    void 회의_수정_바꿀_필드가_없으면_400_NO_FIELDS_TO_UPDATE() throws Exception {
        given(meetingService.updateMeeting(eq(7L), eq(2L), any(UpdateMeetingRequest.class)))
                .willThrow(new NoFieldsToUpdateException());

        mockMvc.perform(patch("/api/meetings/2")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NO_FIELDS_TO_UPDATE"));
    }

    @Test
    void 회의_수정_바디가_JSON이_아니면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(patch("/api/meetings/2")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 방장이_아닌_사람이_삭제하면_403_MEETING_HOST_ONLY() throws Exception {
        given(meetingService.deleteMeeting(anyLong(), anyLong())).willThrow(MeetingHostOnlyException.forDelete());

        mockMvc.perform(delete("/api/meetings/2").header(MEMBER_HEADER, "8"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_ONLY"))
                .andExpect(jsonPath("$.message").value("회의 방장만 삭제할 수 있습니다."));
    }

    @Test
    void 회의_종료_성공시_본문_없이_요청해도_200과_KST_종료_시각을_반환한다() throws Exception {
        given(meetingService.endMeeting(7L, 2L))
                .willReturn(new EndMeetingResponse(2L, MeetingStatus.COMPLETED, LocalDateTime.of(2026, 12, 23, 15, 0, 0)));

        mockMvc.perform(post("/api/meetings/2/end").header(MEMBER_HEADER, "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("MEETING_END_SUCCESS"))
                .andExpect(jsonPath("$.message").value("회의가 종료되었습니다."))
                .andExpect(jsonPath("$.data", aMapWithSize(3)))
                .andExpect(jsonPath("$.data.meetingId").value(2))
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.endedAt").value("2026-12-23T15:00:00+09:00"));
    }

    @ParameterizedTest(name = "{2}: {3}")
    @MethodSource("endMeetingFailures")
    void 회의_종료_실패시_명세의_상태와_코드와_메시지를_반환한다(BusinessException exception, int status, String code, String message) throws Exception {
        given(meetingService.endMeeting(7L, 2L)).willThrow(exception);

        mockMvc.perform(post("/api/meetings/2/end").header(MEMBER_HEADER, "7"))
                .andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    private static Stream<Arguments> endMeetingFailures() {
        return Stream.of(
                Arguments.of(new MeetingAccessDeniedException(), 403, "MEETING_ACCESS_DENIED", "해당 회의에 접근 권한이 없습니다."),
                Arguments.of(MeetingHostOnlyException.forEnd(), 403, "MEETING_HOST_ONLY", "회의 방장만 종료할 수 있습니다."),
                Arguments.of(new MeetingNotFoundException(), 404, "MEETING_NOT_FOUND", "회의를 찾을 수 없습니다."),
                Arguments.of(MeetingAlreadyCompletedException.forEnd(), 409, "MEETING_ALREADY_COMPLETED", "이미 종료된 회의입니다."),
                Arguments.of(new MeetingHasActiveAgendaException(), 409, "MEETING_HAS_ACTIVE_AGENDA", "진행 중인 안건을 먼저 종료해 주세요.")
        );
    }

    @Test
    void 회의_종료_요청자_정보가_없으면_401_UNAUTHORIZED() throws Exception {
        mockMvc.perform(post("/api/meetings/2/end"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증 정보가 유효하지 않습니다."));
        verifyNoInteractions(meetingService);
    }

    @Test
    void 회의_종료_경로_ID가_숫자가_아니면_400_INVALID_REQUEST() throws Exception {
        mockMvc.perform(post("/api/meetings/abc/end").header(MEMBER_HEADER, "7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.message").value("요청 값이 올바르지 않습니다."));
        verifyNoInteractions(meetingService);
    }
}
