package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebSocketErrorResponseTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void UNAUTHORIZED는_REST와_다른_WebSocket_문구를_쓴다() {
        WebSocketErrorResponse response = WebSocketErrorResponse.ofSubscribe(ErrorCode.UNAUTHORIZED, "/topic/meetings/2");

        assertThat(response.message()).isEqualTo("인증 정보가 없습니다.");
        assertThat(ErrorCode.UNAUTHORIZED.getMessage()).isEqualTo("인증 정보가 유효하지 않습니다.");
    }

    @Test
    void 값이_없는_필드는_본문에서_뺀다() {
        WebSocketErrorResponse response = WebSocketErrorResponse.ofSubscribe(ErrorCode.INVALID_DESTINATION, null);

        assertThat(objectMapper.valueToTree(response).has("destination")).isFalse();
    }
}
