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

import java.time.LocalDateTime;

// 회원 정보를 관리하는 엔티티
@Entity
@Table(name = "tb_member")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false, unique = true)
    private String email;

    @Column(name = "password")
    private String password;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "d_date")
    private LocalDateTime deletedAt;

    // 회원을 생성한다
    public static Member create(String email, String password, String name) {
        Member member = new Member();
        member.email = email;
        member.password = password;
        member.name = name;
        return member;
    }

    // 회의 파트 테스트 데이터 생성을 위한 기존 팩토리
    public static Member create(String email, String name) {
        return create(email, null, name);
    }

    public void updateNickname(String nickname) {
        this.name = nickname;
    }

    // 회원 탈퇴 시각을 기록한다
    public void withdraw(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }
}
