package com.pubble.pubble_server.domain.member.dto;

import com.pubble.pubble_server.domain.member.entity.Member;

// 회원 기본 정보 응답
public record MemberResponse(
        Long memberId,
        String email,
        String nickname
) {

    public static MemberResponse from(Member member) {
        return new MemberResponse(member.getId(), member.getEmail(), member.getName());
    }
}
