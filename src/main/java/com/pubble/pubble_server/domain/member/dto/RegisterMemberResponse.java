package com.pubble.pubble_server.domain.member.dto;

import com.pubble.pubble_server.domain.member.entity.Member;

// 회원가입 결과
public record RegisterMemberResponse(
        Long memberId,
        String email,
        String nickname
) {

    public static RegisterMemberResponse from(Member member) {
        return new RegisterMemberResponse(member.getId(), member.getEmail(), member.getName());
    }
}
