package com.pubble.pubble_server.domain.member;

import com.jayway.jsonpath.JsonPath;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.member.repository.RefreshTokenRepository;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 실제 MySQL에서 회원가입과 이메일 중복 방지를 검증
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MemberApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private RefreshTokenRepository refreshTokenRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Test
    void 회원가입시_비밀번호를_해싱해_저장하고_같은_이메일은_다시_가입할_수_없다() throws Exception {
        String request = """
                {
                  "email": "integration-member@pubble.com",
                  "password": "password1234!",
                  "passwordConfirm": "password1234!",
                  "nickname": "통합회원",
                  "termsAgreed": true,
                  "privacyAgreed": true
                }
                """;

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("MEMBER_REGISTER_SUCCESS"))
                .andExpect(jsonPath("$.data.email").value("integration-member@pubble.com"))
                .andExpect(jsonPath("$.data.nickname").value("통합회원"));

        Member saved = memberRepository.findByEmail("integration-member@pubble.com").orElseThrow();
        assertThat(saved.getPassword()).isNotEqualTo("password1234!");
        assertThat(passwordEncoder.matches("password1234!", saved.getPassword())).isTrue();

        String loginResponse = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "integration-member@pubble.com", "password": "password1234!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("AUTH_LOGIN_SUCCESS"))
                .andExpect(jsonPath("$.data.member.memberId").value(saved.getId()))
                .andReturn().getResponse().getContentAsString();
        String accessToken = JsonPath.read(loginResponse, "$.data.accessToken");
        String refreshToken = JsonPath.read(loginResponse, "$.data.refreshToken");
        assertThat(jwtTokenProvider.validateToken(accessToken)).isTrue();
        assertThat(jwtTokenProvider.isAccessToken(accessToken)).isTrue();
        assertThat(jwtTokenProvider.isRefreshToken(refreshToken)).isTrue();
        assertThat(refreshTokenRepository.findByMemberIdAndToken(saved.getId(), refreshToken)).isPresent();

        String reissueResponse = mockMvc.perform(post("/api/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_REISSUE_SUCCESS"))
                .andReturn().getResponse().getContentAsString();
        String reissuedAccessToken = JsonPath.read(reissueResponse, "$.data.accessToken");
        String reissuedRefreshToken = JsonPath.read(reissueResponse, "$.data.refreshToken");
        assertThat(jwtTokenProvider.isAccessToken(reissuedAccessToken)).isTrue();
        assertThat(jwtTokenProvider.isRefreshToken(reissuedRefreshToken)).isTrue();
        assertThat(reissuedRefreshToken).isNotEqualTo(refreshToken);
        assertThat(refreshTokenRepository.findByMemberIdAndToken(saved.getId(), reissuedRefreshToken)).isPresent();
        mockMvc.perform(post("/api/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        String logoutRequest = "{\"refreshToken\": \"%s\"}".formatted(reissuedRefreshToken);
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logoutRequest))
                .andExpect(status().isNoContent());
        assertThat(refreshTokenRepository.findById(saved.getId())).isEmpty();
        mockMvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logoutRequest))
                .andExpect(status().isNoContent());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void 인증된_회원은_내_정보를_조회한다() throws Exception {
        Member member = memberRepository.save(Member.create("my-info@pubble.com", "encoded-password", "내정보"));

        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, bearer(member.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEMBER_READ_SUCCESS"))
                .andExpect(jsonPath("$.data.memberId").value(member.getId()))
                .andExpect(jsonPath("$.data.email").value("my-info@pubble.com"))
                .andExpect(jsonPath("$.data.nickname").value("내정보"));
    }

    @Test
    void 존재하지_않는_회원의_내_정보는_404() throws Exception {
        mockMvc.perform(get("/api/users/me").header(HttpHeaders.AUTHORIZATION, bearer(Long.MAX_VALUE)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void JWT로_인증한_회원은_닉네임을_수정한다() throws Exception {
        Member member = memberRepository.save(Member.create("update-info@pubble.com", "encoded-password", "기존닉네임"));
        String accessToken = jwtTokenProvider.createAccessToken(member.getId());

        mockMvc.perform(patch("/api/users/me")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\": \"새닉네임\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEMBER_UPDATE_SUCCESS"))
                .andExpect(jsonPath("$.data.memberId").value(member.getId()))
                .andExpect(jsonPath("$.data.nickname").value("새닉네임"));

        assertThat(memberRepository.findById(member.getId()).orElseThrow().getName()).isEqualTo("새닉네임");
    }

    @Test
    void 회원탈퇴시_soft_delete하고_리프레시_토큰을_폐기한다() throws Exception {
        Member member = memberRepository.save(Member.create(
                "withdraw@pubble.com",
                passwordEncoder.encode("password1234!"),
                "탈퇴회원"
        ));
        String loginResponse = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "withdraw@pubble.com", "password": "password1234!"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String accessToken = JsonPath.read(loginResponse, "$.data.accessToken");
        String refreshToken = JsonPath.read(loginResponse, "$.data.refreshToken");

        mockMvc.perform(delete("/api/users/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNoContent());

        assertThat(memberRepository.findById(member.getId()).orElseThrow().getDeletedAt()).isNotNull();
        assertThat(refreshTokenRepository.findById(member.getId())).isEmpty();
        mockMvc.perform(post("/api/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        mockMvc.perform(get("/api/users/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "withdraw@pubble.com", "password": "password1234!"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mockMvc.perform(delete("/api/users/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_ALREADY_WITHDRAWN"));
    }

    private String bearer(Long memberId) {
        return "Bearer " + jwtTokenProvider.createAccessToken(memberId);
    }
}
