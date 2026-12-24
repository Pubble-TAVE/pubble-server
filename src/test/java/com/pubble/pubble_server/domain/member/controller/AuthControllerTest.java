package com.pubble.pubble_server.domain.member.controller;

import com.pubble.pubble_server.domain.member.dto.LoginRequest;
import com.pubble.pubble_server.domain.member.dto.LoginResponse;
import com.pubble.pubble_server.domain.member.dto.LogoutRequest;
import com.pubble.pubble_server.domain.member.dto.ReissueTokenRequest;
import com.pubble.pubble_server.domain.member.dto.RegisterMemberRequest;
import com.pubble.pubble_server.domain.member.dto.RegisterMemberResponse;
import com.pubble.pubble_server.domain.member.dto.TokenResponse;
import com.pubble.pubble_server.domain.member.exception.EmailAlreadyExistsException;
import com.pubble.pubble_server.domain.member.exception.InvalidCredentialsException;
import com.pubble.pubble_server.domain.member.service.AuthService;
import com.pubble.pubble_server.domain.member.service.MemberService;
import com.pubble.pubble_server.global.config.JacksonConfig;
import com.pubble.pubble_server.global.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, JacksonConfig.class})
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MemberService memberService;
    @MockitoBean
    private AuthService authService;

    @Test
    void 회원가입_성공시_201과_회원_정보를_반환한다() throws Exception {
        given(memberService.register(any(RegisterMemberRequest.class)))
                .willReturn(new RegisterMemberResponse(7L, "member@pubble.com", "퍼블이"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("MEMBER_REGISTER_SUCCESS"))
                .andExpect(jsonPath("$.message").value("회원가입이 완료되었습니다."))
                .andExpect(jsonPath("$.data.memberId").value(7))
                .andExpect(jsonPath("$.data.email").value("member@pubble.com"))
                .andExpect(jsonPath("$.data.nickname").value("퍼블이"));
    }

    @Test
    void 회원가입_필드가_유효하지_않으면_400과_필드별_errors() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "invalid",
                                  "password": "short",
                                  "passwordConfirm": "",
                                  "nickname": "한",
                                  "termsAgreed": false,
                                  "privacyAgreed": false
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder(
                        "email", "password", "passwordConfirm", "nickname", "termsAgreed", "privacyAgreed")));
        verifyNoInteractions(memberService);
    }

    @Test
    void 이메일이_중복되면_409_EMAIL_ALREADY_EXISTS() throws Exception {
        given(memberService.register(any(RegisterMemberRequest.class))).willThrow(new EmailAlreadyExistsException());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRequest()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.message").value("이미 가입된 이메일입니다."));
    }

    @Test
    void 로그인_성공시_토큰과_회원_요약을_반환한다() throws Exception {
        given(authService.login(any(LoginRequest.class))).willReturn(new LoginResponse(
                "access-token",
                "refresh-token",
                new LoginResponse.MemberSummary(7L, "퍼블이")
        ));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "member@pubble.com", "password": "password1234!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("AUTH_LOGIN_SUCCESS"))
                .andExpect(jsonPath("$.data.accessToken").value("access-token"))
                .andExpect(jsonPath("$.data.refreshToken").value("refresh-token"))
                .andExpect(jsonPath("$.data.member.memberId").value(7))
                .andExpect(jsonPath("$.data.member.nickname").value("퍼블이"));
    }

    @Test
    void 로그인_정보가_틀리면_401_INVALID_CREDENTIALS() throws Exception {
        given(authService.login(any(LoginRequest.class))).willThrow(new InvalidCredentialsException());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "member@pubble.com", "password": "wrong-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void 로그아웃_성공시_204() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"refresh-token\"}"))
                .andExpect(status().isNoContent());
        org.mockito.Mockito.verify(authService).logout(new LogoutRequest("refresh-token"));
    }

    @Test
    void 로그아웃_토큰이_비면_400() throws Exception {
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void 토큰_재발급_성공시_새_토큰_쌍을_반환한다() throws Exception {
        given(authService.reissue(any(ReissueTokenRequest.class)))
                .willReturn(new TokenResponse("new-access-token", "new-refresh-token"));

        mockMvc.perform(post("/api/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"refresh-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_REISSUE_SUCCESS"))
                .andExpect(jsonPath("$.data.accessToken").value("new-access-token"))
                .andExpect(jsonPath("$.data.refreshToken").value("new-refresh-token"));
    }

    @Test
    void 토큰_재발급시_리프레시_토큰이_비면_400() throws Exception {
        mockMvc.perform(post("/api/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    private String validRequest() {
        return """
                {
                  "email": "member@pubble.com",
                  "password": "password1234!",
                  "passwordConfirm": "password1234!",
                  "nickname": "퍼블이",
                  "termsAgreed": true,
                  "privacyAgreed": true
                }
                """;
    }
}
