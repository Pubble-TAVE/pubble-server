package com.pubble.pubble_server.domain.member.controller;

import com.pubble.pubble_server.domain.member.dto.MemberResponse;
import com.pubble.pubble_server.domain.member.dto.UpdateMemberRequest;
import com.pubble.pubble_server.domain.member.exception.CurrentMemberNotFoundException;
import com.pubble.pubble_server.domain.member.service.MemberService;
import com.pubble.pubble_server.global.config.JacksonConfig;
import com.pubble.pubble_server.global.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MemberController.class)
@Import({SecurityConfig.class, JacksonConfig.class})
class MemberControllerTest {

    private static final String MEMBER_HEADER = "X-Member-Id";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;

    @Test
    void 내_정보_조회_성공시_회원_정보를_반환한다() throws Exception {
        given(memberService.getMyInfo(7L)).willReturn(new MemberResponse(7L, "member@pubble.com", "퍼블이"));

        mockMvc.perform(get("/api/users/me").header(MEMBER_HEADER, "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("MEMBER_READ_SUCCESS"))
                .andExpect(jsonPath("$.message").value("내 정보 조회에 성공했습니다."))
                .andExpect(jsonPath("$.data.memberId").value(7))
                .andExpect(jsonPath("$.data.email").value("member@pubble.com"))
                .andExpect(jsonPath("$.data.nickname").value("퍼블이"));
    }

    @Test
    void 요청자_헤더가_없으면_401() throws Exception {
        mockMvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        verifyNoInteractions(memberService);
    }

    @Test
    void 회원이_없으면_404_USER_NOT_FOUND() throws Exception {
        given(memberService.getMyInfo(7L)).willThrow(new CurrentMemberNotFoundException());

        mockMvc.perform(get("/api/users/me").header(MEMBER_HEADER, "7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("사용자를 찾을 수 없습니다."));
    }

    @Test
    void 내_정보_수정_성공시_변경된_닉네임을_반환한다() throws Exception {
        given(memberService.updateMyInfo(7L, new UpdateMemberRequest("새닉네임")))
                .willReturn(new MemberResponse(7L, "member@pubble.com", "새닉네임"));

        mockMvc.perform(patch("/api/users/me")
                        .header(MEMBER_HEADER, "7")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nickname\": \"새닉네임\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEMBER_UPDATE_SUCCESS"))
                .andExpect(jsonPath("$.data.nickname").value("새닉네임"));
    }

    @Test
    void 닉네임이_한_글자거나_20자를_넘으면_400() throws Exception {
        mockMvc.perform(patch("/api/users/me")
                        .header(MEMBER_HEADER, "7")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nickname\": \"한\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("nickname"));

        mockMvc.perform(patch("/api/users/me")
                        .header(MEMBER_HEADER, "7")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"nickname\": \"%s\"}".formatted("가".repeat(21))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 회원탈퇴_성공시_204() throws Exception {
        mockMvc.perform(delete("/api/users/me").header(MEMBER_HEADER, "7"))
                .andExpect(status().isNoContent());
        org.mockito.Mockito.verify(memberService).withdraw(7L);
    }
}
