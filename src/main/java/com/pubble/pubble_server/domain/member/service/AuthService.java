package com.pubble.pubble_server.domain.member.service;

import com.pubble.pubble_server.domain.member.dto.LoginRequest;
import com.pubble.pubble_server.domain.member.dto.LoginResponse;
import com.pubble.pubble_server.domain.member.dto.LogoutRequest;
import com.pubble.pubble_server.domain.member.dto.ReissueTokenRequest;
import com.pubble.pubble_server.domain.member.dto.TokenResponse;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.entity.RefreshToken;
import com.pubble.pubble_server.domain.member.exception.InvalidCredentialsException;
import com.pubble.pubble_server.domain.member.exception.InvalidRefreshTokenException;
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

    // 유효한 Refresh Token을 새 Access·Refresh Token으로 교체한다
    @Transactional
    public TokenResponse reissue(ReissueTokenRequest request) {
        String token = request.refreshToken();
        if (!jwtTokenProvider.validateToken(token) || !jwtTokenProvider.isRefreshToken(token)) {
            throw new InvalidRefreshTokenException();
        }

        Long memberId = jwtTokenProvider.getMemberId(token);
        memberRepository.findByIdAndDeletedAtIsNull(memberId)
                .orElseThrow(InvalidRefreshTokenException::new);
        RefreshToken saved = refreshTokenRepository.findByMemberIdAndToken(memberId, token)
                .orElseThrow(InvalidRefreshTokenException::new);

        String newAccessToken = jwtTokenProvider.createAccessToken(memberId);
        String newRefreshToken = jwtTokenProvider.createRefreshToken(memberId);
        saved.update(newRefreshToken, refreshExpiredAt());
        return new TokenResponse(newAccessToken, newRefreshToken);
    }

    private void saveOrUpdateRefreshToken(Long memberId, String token) {
        LocalDateTime expiredAt = refreshExpiredAt();
        refreshTokenRepository.findById(memberId)
                .ifPresentOrElse(
                        existing -> existing.update(token, expiredAt),
                        () -> refreshTokenRepository.save(new RefreshToken(memberId, token, expiredAt))
                );
    }

    private LocalDateTime refreshExpiredAt() {
        return LocalDateTime.ofInstant(
                Instant.now().plusMillis(jwtProperties.expiration().refresh()),
                ZoneId.systemDefault()
        );
    }
}
