package com.pubble.pubble_server.global.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JwtTokenProviderTest {

    private static final String SECRET = "pubble-jwt-test-secret-key-must-be-at-least-32-bytes";

    private final JwtTokenProvider jwtTokenProvider = new JwtTokenProvider(
            new JwtProperties(SECRET, new JwtProperties.Expiration(60_000L, 120_000L))
    );

    @Test
    void 액세스_토큰에_회원_ID와_토큰_종류를_담는다() {
        String token = jwtTokenProvider.createAccessToken(7L);

        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.isAccessToken(token)).isTrue();
        assertThat(jwtTokenProvider.isRefreshToken(token)).isFalse();
        assertThat(jwtTokenProvider.getMemberId(token)).isEqualTo(7L);
    }

    @Test
    void 리프레시_토큰에_회원_ID와_토큰_종류를_담는다() {
        String token = jwtTokenProvider.createRefreshToken(7L);

        assertThat(jwtTokenProvider.validateToken(token)).isTrue();
        assertThat(jwtTokenProvider.isRefreshToken(token)).isTrue();
        assertThat(jwtTokenProvider.isAccessToken(token)).isFalse();
        assertThat(jwtTokenProvider.getMemberId(token)).isEqualTo(7L);
    }

    @Test
    void 변조된_토큰은_유효하지_않다() {
        String token = jwtTokenProvider.createAccessToken(7L) + "tampered";

        assertThat(jwtTokenProvider.validateToken(token)).isFalse();
    }

    @Test
    void 만료된_리프레시_토큰은_유효하지_않다() {
        JwtTokenProvider expiredTokenProvider = new JwtTokenProvider(
                new JwtProperties(SECRET, new JwtProperties.Expiration(60_000L, -1L))
        );

        String token = expiredTokenProvider.createRefreshToken(7L);

        assertThat(expiredTokenProvider.validateToken(token)).isFalse();
    }

    @Test
    void 연속_발급한_리프레시_토큰은_서로_다르다() {
        String first = jwtTokenProvider.createRefreshToken(7L);
        String second = jwtTokenProvider.createRefreshToken(7L);

        assertThat(second).isNotEqualTo(first);
    }
}
