package com.pubble.pubble_server.global.security;

import com.jayway.jsonpath.JsonPath;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 실제 보안 설정에서 JWT 인증이 모든 API에 적용되는지 검증
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class JwtAuthenticationIntegrationTest {

    private static final String PROTECTED_PATH = "/api/projects";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JwtProperties jwtProperties;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 토큰이_없으면_공통_응답_형식의_401() throws Exception {
        assertUnauthorized(mockMvc.perform(get(PROTECTED_PATH)));
    }

    @Test
    void X_Member_Id_헤더만으로는_인증되지_않는다() throws Exception {
        assertUnauthorized(mockMvc.perform(get(PROTECTED_PATH).header("X-Member-Id", "1")));
    }

    @Test
    void 만료되거나_위조된_토큰과_리프레시_토큰은_401() throws Exception {
        JwtTokenProvider expired = new JwtTokenProvider(
                new JwtProperties(jwtProperties.secretKey(), new JwtProperties.Expiration(-1_000L, -1_000L)));
        JwtTokenProvider otherKey = new JwtTokenProvider(
                new JwtProperties("another-secret-key-that-is-at-least-32-bytes", jwtProperties.expiration()));

        assertUnauthorized(getWithToken(expired.createAccessToken(1L)));
        assertUnauthorized(getWithToken(otherKey.createAccessToken(1L)));
        assertUnauthorized(getWithToken(jwtTokenProvider.createRefreshToken(1L)));
        assertUnauthorized(getWithToken("not-a-jwt"));
    }

    // 컨트롤러가 요청자를 확인하지 않아도 보안 설정에서 막히는지 확인
    @Test
    void 허용하지_않은_경로는_컨트롤러가_없어도_401() throws Exception {
        assertUnauthorized(mockMvc.perform(get("/api/unknown")));
        assertUnauthorized(mockMvc.perform(get("/api/auth/unknown")));
    }

    // 빈 본문이라 400이 나오면 인증에 막히지 않고 입력 검증까지 도달한 것이다
    @ParameterizedTest
    @ValueSource(strings = {"/api/auth/register", "/api/auth/login", "/api/auth/logout", "/api/auth/token/refresh"})
    void 로그인_관련_API는_토큰_없이_호출할_수_있다(String path) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void API_문서는_토큰_없이_볼_수_있고_임시_헤더가_없다() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("bearerAuth")))
                .andExpect(content().string(not(containsString("X-Member-Id"))));
    }

    @Test
    void 회원가입하고_로그인해_받은_토큰으로_회의를_만들고_종료한다() throws Exception {
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "jwt-flow@pubble.com", "password": "password1234!", "passwordConfirm": "password1234!",
                         "nickname": "퍼블이", "termsAgreed": true, "privacyAgreed": true}
                        """))
                .andExpect(status().isCreated());
        String login = body(mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email": "jwt-flow@pubble.com", "password": "password1234!"}
                        """))
                .andExpect(status().isOk()));
        String token = JsonPath.read(login, "$.data.accessToken");

        Number projectId = JsonPath.read(body(postWithToken("/api/projects", token, "{\"name\": \"프로젝트\"}")
                .andExpect(status().isCreated())), "$.data.projectId");
        Number meetingId = JsonPath.read(body(postWithToken("/api/projects/" + projectId + "/meetings", token,
                "{\"title\": \"회의\", \"agenda\": {\"title\": \"안건\"}}")
                .andExpect(status().isCreated())), "$.data.meetingId");
        // 안건 종료 API가 아직 없어 이 회의의 안건만 DB에서 직접 완료로 바꾼다
        jdbcTemplate.update("update tb_agenda set status = 'COMPLETED' where meeting_id = ?", meetingId.longValue());

        postWithToken("/api/meetings/" + meetingId + "/end", token, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        mockMvc.perform(get("/api/meetings/" + meetingId + "/members").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("퍼블이")));
    }

    private ResultActions getWithToken(String token) throws Exception {
        return mockMvc.perform(get(PROTECTED_PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions postWithToken(String path, String token, String body) throws Exception {
        return mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private static void assertUnauthorized(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증 정보가 유효하지 않습니다."))
                .andExpect(jsonPath("$.data").doesNotExist());
    }
}
