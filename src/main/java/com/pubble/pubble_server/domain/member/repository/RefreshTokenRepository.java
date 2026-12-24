package com.pubble.pubble_server.domain.member.repository;

import com.pubble.pubble_server.domain.member.entity.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// Refresh Token 저장과 조회를 담당하는 리포지토리
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByMemberIdAndToken(Long memberId, String token);
}
