package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.response.ApiResponse.FieldErrorDetail;

import java.util.List;

// 에러 경로(/user/queue/errors)로 보내는 본문. ApiResponse의 실패 형식에 어떤 요청의 에러인지 구분하는 필드를 더한다
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WebSocketErrorResponse(
        int status,
        boolean success,
        String code,
        String message,
        String clientMessageId,
        String destination,
        List<FieldErrorDetail> errors
) {

    // 전송 실패는 clientMessageId를 담고, 읽음 실패는 구분 필드가 없다. errors는 입력값 오류일 때만 담는다
    public static WebSocketErrorResponse ofMessage(ErrorCode errorCode, String clientMessageId, List<FieldErrorDetail> errors) {
        return new WebSocketErrorResponse(errorCode.getStatus().value(), false, errorCode.name(),
                StompErrorHandler.resolveMessage(errorCode), clientMessageId, null, errors);
    }

    public static WebSocketErrorResponse ofSubscribe(ErrorCode errorCode, String destination) {
        return new WebSocketErrorResponse(errorCode.getStatus().value(), false, errorCode.name(),
                StompErrorHandler.resolveMessage(errorCode), null, destination, null);
    }
}
