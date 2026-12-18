package com.pubble.pubble_server.domain.member.repository;

import com.pubble.pubble_server.domain.member.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;

// 임시: 회원 파트 병합 시 교체
public interface MemberRepository extends JpaRepository<Member, Long> {
}
