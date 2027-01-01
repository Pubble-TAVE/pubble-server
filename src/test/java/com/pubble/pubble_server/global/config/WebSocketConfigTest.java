package com.pubble.pubble_server.global.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.StompWebSocketEndpointRegistration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class WebSocketConfigTest {

    private final StompEndpointRegistry registry = mock(StompEndpointRegistry.class);
    private final StompWebSocketEndpointRegistration endpoint = mock(StompWebSocketEndpointRegistration.class);

    @Test
    void 허용_Origin은_쉼표로_나누고_공백과_빈_항목을_버린다() {
        register(" https://pubble.example , ,http://localhost:[*],");

        verify(endpoint).setAllowedOriginPatterns("https://pubble.example", "http://localhost:[*]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", ",", " , "})
    void 빈_값은_전체_허용이_아니라_허용_목록_없음이다(String allowedOrigins) {
        register(allowedOrigins);

        verify(endpoint).setAllowedOriginPatterns();
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://pubble.kr", "https://*.pubble.kr", "https://pubble.kr:8443", "http://localhost", "http://localhost:3000",
            "http://localhost:[*]", "http://127.0.0.1:5173"})
    void 정확한_주소와_하위_도메인과_포트_와일드카드는_쓸_수_있다(String allowedOrigin) {
        register(allowedOrigin);

        verify(endpoint).setAllowedOriginPatterns(allowedOrigin);
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "**", "http://*", "https://*", "*://*", "https://*:[*]", "https://*:443", "https://*.*", "*.*", "http*", "https:*",
            "https://*.com", "https://*.kr", "*pubble*", "https://pubble.*", "https://*pubble.kr", "https://a.*.pubble.kr", "*://pubble.kr",
            "https://pubble.kr, *", "pubble.kr", "https://pubble.kr/", "https://pubble.kr/app", "null", "http://localhost:[8080,8081]"})
    void 여러_사이트를_허용하거나_형식이_잘못된_값이면_서버를_시작하지_않는다(String allowedOrigins) {
        assertThatThrownBy(() -> new WebSocketConfig(null, null, null, null, allowedOrigins))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WEBSOCKET_ALLOWED_ORIGINS");
    }

    private void register(String allowedOrigins) {
        given(registry.addEndpoint("/ws")).willReturn(endpoint);
        new WebSocketConfig(null, null, null, null, allowedOrigins).registerStompEndpoints(registry);
    }
}
