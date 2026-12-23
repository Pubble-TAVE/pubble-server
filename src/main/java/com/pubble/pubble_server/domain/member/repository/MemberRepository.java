package com.pubble.pubble_server.domain.member.repository;

import com.pubble.pubble_server.domain.member.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberRepository extends JpaRepository<Member, Long> {
}
