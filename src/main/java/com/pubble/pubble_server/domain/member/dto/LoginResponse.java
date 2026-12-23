package com.pubble.pubble_server.domain.member.dto;

import com.pubble.pubble_server.domain.member.entity.Member;

// 로그인 성공 시 발급한 토큰과 회원 요약
public record LoginResponse(
        String accessToken,
        String refreshToken,
        MemberSummary member
) {

    public static LoginResponse of(String accessToken, String refreshToken, Member member) {
        return new LoginResponse(accessToken, refreshToken, new MemberSummary(member.getId(), member.getName()));
    }

    public record MemberSummary(Long memberId, String nickname) {
    }
}
