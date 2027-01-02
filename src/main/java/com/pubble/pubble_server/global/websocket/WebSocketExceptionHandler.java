package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.response.ApiResponse.FieldErrorDetail;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.messaging.Message;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.web.bind.annotation.ControllerAdvice;

import java.io.IOException;
import java.util.List;

// 메시지 전송·읽음(SEND /app/...) 처리 중 생긴 예외를 요청한 세션의 에러 경로로 보낸다. REST 예외는 GlobalExceptionHandler가 맡는다
@Slf4j
@ControllerAdvice
public class WebSocketExceptionHandler {

    // 전송 경로: /app/meetings/{meetingId}/messages
    private static final String SEND_DESTINATION_SUFFIX = "/messages";

    private final WebSocketErrorSender webSocketErrorSender;
    private final ObjectMapper objectMapper;

    // @ControllerAdvice는 @WebMvcTest에서도 만들어지는데 거기에는 WebSocket 빈이 없어, 처음 쓸 때 찾도록 미룬다
    public WebSocketExceptionHandler(@Lazy WebSocketErrorSender webSocketErrorSender, ObjectMapper objectMapper) {
        this.webSocketErrorSender = webSocketErrorSender;
        this.objectMapper = objectMapper;
    }

    @MessageExceptionHandler
    public void handleBusinessException(BusinessException e, Message<?> message) {
        reject(message, e.getErrorCode(), e, null);
    }

    // 본문 검증 실패: 필드별 사유를 errors에 담는다. 본문이 비어 있으면 필드 오류가 없어 errors를 뺀다
    @MessageExceptionHandler
    public void handleMethodArgumentNotValid(MethodArgumentNotValidException e, Message<?> message) {
        List<FieldErrorDetail> errors = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();
        reject(message, ErrorCode.INVALID_REQUEST, e, errors.isEmpty() ? null : errors);
    }

    // 읽을 수 없는 본문, Long 범위를 넘는 경로의 회의 ID. 숫자가 아닌 ID는 StompAuthInterceptor가 먼저 막는다
    @MessageExceptionHandler({MessageConversionException.class, ConversionFailedException.class})
    public void handleInvalidRequest(Exception e, Message<?> message) {
        reject(message, ErrorCode.INVALID_REQUEST, e, null);
    }

    // 예외 문구에는 SQL이나 메시지 내용이 섞일 수 있어 원인 종류만 남긴다
    @MessageExceptionHandler
    public void handleException(Exception e, Message<?> message) {
        log.error("메시지 처리 실패: code={}, cause={}", ErrorCode.INTERNAL_SERVER_ERROR, e.getClass().getName());
        send(message, ErrorCode.INTERNAL_SERVER_ERROR, null);
    }

    private void reject(Message<?> message, ErrorCode errorCode, Exception cause, List<FieldErrorDetail> errors) {
        log.info("메시지 거절: code={}, cause={}", errorCode, cause.getClass().getName());
        send(message, errorCode, errors);
    }

    private void send(Message<?> message, ErrorCode errorCode, List<FieldErrorDetail> errors) {
        webSocketErrorSender.sendMessageError(SimpMessageHeaderAccessor.getSessionId(message.getHeaders()),
                errorCode, extractClientMessageId(message), errors);
    }

    // 전송 실패일 때만 원문에서 꺼낸다. 본문을 읽을 수 없거나 값이 문자열이 아니면 없이 보낸다
    private String extractClientMessageId(Message<?> message) {
        String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
        if (destination == null || !destination.endsWith(SEND_DESTINATION_SUFFIX) || !(message.getPayload() instanceof byte[] body)) {
            return null;
        }
        try {
            JsonNode clientMessageId = objectMapper.readTree(body).path("clientMessageId");
            return clientMessageId.textValue();
        } catch (IOException e) {
            return null;
        }
    }
}
