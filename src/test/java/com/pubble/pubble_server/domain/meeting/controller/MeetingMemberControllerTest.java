package com.pubble.pubble_server.domain.meeting.controller;

import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersRequest;
import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostCannotLeaveException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingMemberNotFoundException;
import com.pubble.pubble_server.domain.meeting.service.MeetingMemberService;
import com.pubble.pubble_server.global.config.JacksonConfig;
import com.pubble.pubble_server.global.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MeetingMemberController.class)
@Import({SecurityConfig.class, JacksonConfig.class})
class MeetingMemberControllerTest {

    private static final String MEMBER_HEADER = "X-Member-Id";
    private static final LocalDateTime ADDED_AT = LocalDateTime.of(2026, 12, 15, 18, 0, 0);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MeetingMemberService meetingMemberService;

    @Test
    void 회의_멤버_목록은_isMe_필드명과_KST_시각으로_응답한다() throws Exception {
        given(meetingMemberService.getMeetingMembers(7L, 12L)).willReturn(new MeetingMembersResponse(12L, List.of(
                new MeetingMembersResponse.MemberItem(7L, "방장", MeetingRole.HOST, true, ADDED_AT),
                new MeetingMembersResponse.MemberItem(5L, "팀원", MeetingRole.MEMBER, false, ADDED_AT))));

        mockMvc.perform(get("/api/meetings/12/members").header(MEMBER_HEADER, "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEETING_MEMBER_LIST_READ_SUCCESS"))
                .andExpect(jsonPath("$.data.meetingId").value(12))
                .andExpect(jsonPath("$.data.members[0].memberId").value(7))
                .andExpect(jsonPath("$.data.members[0].name").value("방장"))
                .andExpect(jsonPath("$.data.members[0].role").value("HOST"))
                .andExpect(jsonPath("$.data.members[0].isMe").value(true))
                .andExpect(jsonPath("$.data.members[0].me").doesNotExist())
                .andExpect(jsonPath("$.data.members[0].addedAt").value("2026-12-15T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.members[1].isMe").value(false));
    }

    @Test
    void 회의_멤버_추가_성공시_201과_추가_결과를_반환한다() throws Exception {
        given(meetingMemberService.addMeetingMembers(eq(7L), eq(12L), any(AddMeetingMembersRequest.class)))
                .willReturn(new AddMeetingMembersResponse(12L,
                        List.of(new AddMeetingMembersResponse.AddedMember(5L, "팀원", MeetingRole.MEMBER, ADDED_AT)),
                        List.of(8L)));

        mockMvc.perform(post("/api/meetings/12/members")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberIds\": [5, 8]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.code").value("MEETING_MEMBER_ADD_SUCCESS"))
                .andExpect(jsonPath("$.data.addedMembers[0].memberId").value(5))
                .andExpect(jsonPath("$.data.addedMembers[0].role").value("MEMBER"))
                .andExpect(jsonPath("$.data.addedMembers[0].addedAt").value("2026-12-15T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.alreadyMemberIds").value(contains(8)));
    }

    @Test
    void 회의_멤버_추가_전원이_이미_멤버여도_빈_배열을_포함한다() throws Exception {
        given(meetingMemberService.addMeetingMembers(eq(7L), eq(12L), any(AddMeetingMembersRequest.class)))
                .willReturn(new AddMeetingMembersResponse(12L, List.of(), List.of(5L)));

        mockMvc.perform(post("/api/meetings/12/members")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberIds\": [5]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.addedMembers").isArray())
                .andExpect(jsonPath("$.data.addedMembers").isEmpty());
    }

    @Test
    void 회의_멤버_추가_memberIds가_빈_배열이면_400() throws Exception {
        mockMvc.perform(post("/api/meetings/12/members")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberIds\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.errors[0].field").value("memberIds"))
                .andExpect(jsonPath("$.errors[0].reason").value("추가할 회원을 한 명 이상 지정해야 합니다."));
        verifyNoInteractions(meetingMemberService);
    }

    @Test
    void 회의_멤버_추가_memberIds가_없거나_null_원소면_400() throws Exception {
        mockMvc.perform(post("/api/meetings/12/members")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("memberIds"));
        mockMvc.perform(post("/api/meetings/12/members")
                        .header(MEMBER_HEADER, "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberIds\": [5, null]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(startsWith("memberIds[1]")));
        verifyNoInteractions(meetingMemberService);
    }

    @Test
    void 회의_나가기_성공시_204와_빈_본문() throws Exception {
        mockMvc.perform(delete("/api/meetings/12/members/me").header(MEMBER_HEADER, "5"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(meetingMemberService).leaveMeeting(5L, 12L);
        verify(meetingMemberService, never()).removeMeetingMember(any(), any(), any());
    }

    @Test
    void 방장이_나가면_409_MEETING_HOST_CANNOT_LEAVE() throws Exception {
        willThrow(new MeetingHostCannotLeaveException()).given(meetingMemberService).leaveMeeting(7L, 12L);

        mockMvc.perform(delete("/api/meetings/12/members/me").header(MEMBER_HEADER, "7"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEETING_HOST_CANNOT_LEAVE"));
    }

    @Test
    void 회의_멤버_내보내기_성공시_204이고_나가기와_경로가_겹치지_않는다() throws Exception {
        mockMvc.perform(delete("/api/meetings/12/members/5").header(MEMBER_HEADER, "7"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(meetingMemberService).removeMeetingMember(7L, 12L, 5L);
        verify(meetingMemberService, never()).leaveMeeting(any(), any());
    }

    @Test
    void 내보낼_대상이_회의_멤버가_아니면_404_MEETING_MEMBER_NOT_FOUND() throws Exception {
        willThrow(new MeetingMemberNotFoundException()).given(meetingMemberService).removeMeetingMember(7L, 12L, 99L);

        mockMvc.perform(delete("/api/meetings/12/members/99").header(MEMBER_HEADER, "7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MEETING_MEMBER_NOT_FOUND"));
    }

    @Test
    void 요청자_헤더가_없으면_401() throws Exception {
        mockMvc.perform(delete("/api/meetings/12/members/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(meetingMemberService);
    }
}
