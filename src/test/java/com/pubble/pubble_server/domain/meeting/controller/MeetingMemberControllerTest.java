package com.pubble.pubble_server.domain.meeting.controller;

import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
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
}
