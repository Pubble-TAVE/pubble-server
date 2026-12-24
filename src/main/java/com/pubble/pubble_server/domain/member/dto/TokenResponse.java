package com.pubble.pubble_server.domain.member.dto;

// 재발급한 Access·Refresh Token 응답
public record TokenResponse(
        String accessToken,
        String refreshToken
) {
}
