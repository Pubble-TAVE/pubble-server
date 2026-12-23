package com.pubble.pubble_server.domain.member.dto;

import jakarta.validation.constraints.NotBlank;

// 토큰 재발급 요청
public record ReissueTokenRequest(
        @NotBlank(message = "리프레시 토큰은 필수입니다.")
        String refreshToken
) {
}
