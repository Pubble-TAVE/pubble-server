package com.pubble.pubble_server.domain.member.repository;

import com.pubble.pubble_server.domain.member.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// 회원 데이터 접근을 담당하는 리포지토리
public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByEmail(String email);

    Optional<Member> findByEmailAndDeletedAtIsNull(String email);

    Optional<Member> findByIdAndDeletedAtIsNull(Long memberId);

    boolean existsByEmail(String email);
}
