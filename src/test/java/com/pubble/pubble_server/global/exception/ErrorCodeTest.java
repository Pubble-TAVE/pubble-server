package com.pubble.pubble_server.global.exception;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.global.response.ApiResponse;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorCodeTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @ParameterizedTest
    @CsvSource({
            "TOKEN_EXPIRED, 토큰이 만료되었습니다.",
            "INVALID_TOKEN, 유효하지 않은 토큰입니다."
    })
    void 웹소켓_인증_에러_코드는_401과_명세_문구를_갖는다(String code, String message) {
        ErrorCode errorCode = ErrorCode.valueOf(code);

        assertThat(errorCode.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(errorCode.getMessage()).isEqualTo(message);

        JsonNode body = objectMapper.valueToTree(ApiResponse.error(errorCode, errorCode.getMessage()));
        assertThat(body.properties()).hasSize(4);
        assertThat(body.path("status").asInt()).isEqualTo(401);
        assertThat(body.path("success").asBoolean(true)).isFalse();
        assertThat(body.path("code").asText()).isEqualTo(code);
        assertThat(body.path("message").asText()).isEqualTo(message);
    }

    // WebSocket 에러 코드를 추가해도 REST가 쓰는 인증 문구는 그대로여야 한다
    @ParameterizedTest
    @CsvSource({
            "UNAUTHORIZED, 인증 정보가 유효하지 않습니다.",
            "INVALID_CREDENTIALS, 이메일 또는 비밀번호가 올바르지 않습니다.",
            "INVALID_REFRESH_TOKEN, 리프레시 토큰이 유효하지 않습니다."
    })
    void 기존_REST_인증_에러_코드의_상태와_문구를_유지한다(String code, String message) {
        ErrorCode errorCode = ErrorCode.valueOf(code);

        assertThat(errorCode.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(errorCode.getMessage()).isEqualTo(message);
    }
}
