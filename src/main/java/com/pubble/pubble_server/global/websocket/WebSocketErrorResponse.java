package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pubble.pubble_server.global.exception.ErrorCode;

// 에러 경로(/user/queue/errors)로 보내는 본문. ApiResponse의 실패 형식에 어떤 요청의 에러인지 구분하는 필드를 더한다
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WebSocketErrorResponse(
        int status,
        boolean success,
        String code,
        String message,
        String destination
) {

    public static WebSocketErrorResponse ofSubscribe(ErrorCode errorCode, String destination) {
        return new WebSocketErrorResponse(errorCode.getStatus().value(), false, errorCode.name(),
                StompErrorHandler.resolveMessage(errorCode), destination);
    }
}
