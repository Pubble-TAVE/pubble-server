package com.pubble.pubble_server.domain.member;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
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

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }
}
