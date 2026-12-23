package com.pubble.pubble_server.domain.member.repository;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

// 회원 이메일 조회와 중복 확인 쿼리를 실제 MySQL에서 검증
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MemberRepositoryTest {

    @Autowired
    private MemberRepository memberRepository;

    @Test
    void 이메일로_회원을_조회한다() {
        Member member = memberRepository.save(Member.create("member@pubble.com", "encoded-password", "회원"));

        assertThat(memberRepository.findByEmail("member@pubble.com")).contains(member);
        assertThat(memberRepository.findByEmail("missing@pubble.com")).isEmpty();
    }

    @Test
    void 이메일_존재_여부를_확인한다() {
        memberRepository.save(Member.create("member@pubble.com", "encoded-password", "회원"));

        assertThat(memberRepository.existsByEmail("member@pubble.com")).isTrue();
        assertThat(memberRepository.existsByEmail("missing@pubble.com")).isFalse();
    }
}
