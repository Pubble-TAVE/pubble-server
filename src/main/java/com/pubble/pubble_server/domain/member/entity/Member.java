package com.pubble.pubble_server.domain.member.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 회원 (tb_member)
// 임시: 회원 파트 병합 전 최소 매핑. 병합 시 회원 파트 엔티티로 교체
@Entity
@Table(name = "tb_member")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "password")
    private String password;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    // 임시: 회원가입 구현 전 테스트 데이터 생성용
    public static Member create(String email, String name) {
        Member member = new Member();
        member.email = email;
        member.name = name;
        return member;
    }
}
