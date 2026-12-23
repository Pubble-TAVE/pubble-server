package com.pubble.pubble_server.domain.member.service;

import com.pubble.pubble_server.domain.member.dto.LoginRequest;
import com.pubble.pubble_server.domain.member.dto.LoginResponse;
import com.pubble.pubble_server.domain.member.dto.LogoutRequest;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.entity.RefreshToken;
import com.pubble.pubble_server.domain.member.exception.InvalidCredentialsException;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.member.repository.RefreshTokenRepository;
import com.pubble.pubble_server.global.security.JwtProperties;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private MemberRepository memberRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtTokenProvider jwtTokenProvider;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties("secret", new JwtProperties.Expiration(60_000L, 120_000L));
        authService = new AuthService(memberRepository, refreshTokenRepository, passwordEncoder, jwtTokenProvider, properties);
    }

    @Test
    void 로그인시_토큰과_회원_요약을_반환하고_리프레시_토큰을_저장한다() {
        Member member = member();
        given(memberRepository.findByEmailAndDeletedAtIsNull("member@pubble.com")).willReturn(Optional.of(member));
        given(passwordEncoder.matches("password1234!", "encoded-password")).willReturn(true);
        given(jwtTokenProvider.createAccessToken(7L)).willReturn("access-token");
        given(jwtTokenProvider.createRefreshToken(7L)).willReturn("refresh-token");
        given(refreshTokenRepository.findById(7L)).willReturn(Optional.empty());

        LoginResponse response = authService.login(new LoginRequest("member@pubble.com", "password1234!"));

        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.refreshToken()).isEqualTo("refresh-token");
        assertThat(response.member().memberId()).isEqualTo(7L);
        assertThat(response.member().nickname()).isEqualTo("퍼블이");
        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());
        assertThat(captor.getValue().getMemberId()).isEqualTo(7L);
        assertThat(captor.getValue().getToken()).isEqualTo("refresh-token");
        assertThat(captor.getValue().getExpiredAt()).isNotNull();
    }

    @Test
    void 다시_로그인하면_기존_리프레시_토큰을_갱신한다() {
        Member member = member();
        RefreshToken saved = new RefreshToken(7L, "old-token", java.time.LocalDateTime.now());
        given(memberRepository.findByEmailAndDeletedAtIsNull("member@pubble.com")).willReturn(Optional.of(member));
        given(passwordEncoder.matches("password1234!", "encoded-password")).willReturn(true);
        given(jwtTokenProvider.createAccessToken(7L)).willReturn("access-token");
        given(jwtTokenProvider.createRefreshToken(7L)).willReturn("new-token");
        given(refreshTokenRepository.findById(7L)).willReturn(Optional.of(saved));

        authService.login(new LoginRequest("member@pubble.com", "password1234!"));

        assertThat(saved.getToken()).isEqualTo("new-token");
        verify(refreshTokenRepository, never()).save(saved);
    }

    @Test
    void 이메일이_없거나_비밀번호가_다르면_같은_인증_실패_예외() {
        given(memberRepository.findByEmailAndDeletedAtIsNull("missing@pubble.com")).willReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("missing@pubble.com", "password1234!")))
                .isInstanceOf(InvalidCredentialsException.class);

        Member member = member();
        given(memberRepository.findByEmailAndDeletedAtIsNull("member@pubble.com")).willReturn(Optional.of(member));
        given(passwordEncoder.matches("wrong-password", "encoded-password")).willReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("member@pubble.com", "wrong-password")))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(jwtTokenProvider, never()).createAccessToken(7L);
    }

    @Test
    void 로그아웃시_저장된_리프레시_토큰을_삭제한다() {
        LogoutRequest request = new LogoutRequest("refresh-token");
        RefreshToken saved = new RefreshToken(7L, "refresh-token", java.time.LocalDateTime.now().plusDays(1));
        given(jwtTokenProvider.validateToken("refresh-token")).willReturn(true);
        given(jwtTokenProvider.getMemberId("refresh-token")).willReturn(7L);
        given(refreshTokenRepository.findByMemberIdAndToken(7L, "refresh-token")).willReturn(Optional.of(saved));

        authService.logout(request);

        verify(refreshTokenRepository).delete(saved);
    }

    @Test
    void 유효하지_않거나_이미_삭제된_토큰의_로그아웃은_멱등_처리한다() {
        given(jwtTokenProvider.validateToken("invalid-token")).willReturn(false);

        authService.logout(new LogoutRequest("invalid-token"));

        verify(jwtTokenProvider, never()).getMemberId("invalid-token");
        verify(refreshTokenRepository, never()).delete(any());
    }

    private Member member() {
        Member member = Member.create("member@pubble.com", "encoded-password", "퍼블이");
        ReflectionTestUtils.setField(member, "id", 7L);
        return member;
    }
}
