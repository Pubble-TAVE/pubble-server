package com.pubble.pubble_server.domain.member.repository;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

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

    @Test
    void soft_delete된_회원은_활성_조회에서_제외되고_이메일은_중복으로_유지된다() {
        Member member = Member.create("withdrawn@pubble.com", "encoded-password", "탈퇴회원");
        member.withdraw(LocalDateTime.of(2026, 12, 23, 15, 0));
        memberRepository.save(member);

        assertThat(memberRepository.findById(member.getId())).contains(member);
        assertThat(memberRepository.findByIdAndDeletedAtIsNull(member.getId())).isEmpty();
        assertThat(memberRepository.findByEmailAndDeletedAtIsNull("withdrawn@pubble.com")).isEmpty();
        assertThat(memberRepository.existsByEmail("withdrawn@pubble.com")).isTrue();
    }
}
