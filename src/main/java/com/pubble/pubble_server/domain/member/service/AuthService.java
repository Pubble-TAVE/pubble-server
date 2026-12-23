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
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

// 로그인과 로그아웃 토큰 흐름을 담당하는 서비스
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    private final MemberRepository memberRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;

    @Transactional
    public LoginResponse login(LoginRequest request) {
        Member member = memberRepository.findByEmailAndDeletedAtIsNull(request.email())
                .orElseThrow(InvalidCredentialsException::new);
        if (member.getPassword() == null || !passwordEncoder.matches(request.password(), member.getPassword())) {
            throw new InvalidCredentialsException();
        }

        String accessToken = jwtTokenProvider.createAccessToken(member.getId());
        String refreshToken = jwtTokenProvider.createRefreshToken(member.getId());
        saveOrUpdateRefreshToken(member.getId(), refreshToken);
        return LoginResponse.of(accessToken, refreshToken, member);
    }

    // 저장된 Refresh Token을 삭제해 로그인 세션을 종료한다
    @Transactional
    public void logout(LogoutRequest request) {
        if (!jwtTokenProvider.validateToken(request.refreshToken())) {
            return;
        }
        Long memberId = jwtTokenProvider.getMemberId(request.refreshToken());
        refreshTokenRepository.findByMemberIdAndToken(memberId, request.refreshToken())
                .ifPresent(refreshTokenRepository::delete);
    }

    private void saveOrUpdateRefreshToken(Long memberId, String token) {
        LocalDateTime expiredAt = LocalDateTime.ofInstant(
                Instant.now().plusMillis(jwtProperties.expiration().refresh()),
                ZoneId.systemDefault()
        );
        refreshTokenRepository.findById(memberId)
                .ifPresentOrElse(
                        existing -> existing.update(token, expiredAt),
                        () -> refreshTokenRepository.save(new RefreshToken(memberId, token, expiredAt))
                );
    }
}
