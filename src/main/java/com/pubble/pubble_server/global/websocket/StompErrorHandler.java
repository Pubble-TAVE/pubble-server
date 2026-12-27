package com.pubble.pubble_server.global.websocket;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompConversionException;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

// STOMP 요청 처리 실패를 공통 에러 형식의 ERROR 프레임으로 바꾼다. 전송 후 연결은 Spring이 끊는다
@Slf4j
@Component
@RequiredArgsConstructor
public class StompErrorHandler extends StompSubProtocolErrorHandler {

    private static final String UNAUTHORIZED_MESSAGE = "인증 정보가 없습니다.";

    private final ObjectMapper objectMapper;

    // clientHeaders는 요청을 해석하지 못했으면 null, cause는 서버가 스스로 만든 ERROR(heart-beat 시간 초과 등)면 null이다
    @Override
    protected Message<byte[]> handleInternal(StompHeaderAccessor errorHeaders, byte[] errorPayload,
                                             Throwable cause, StompHeaderAccessor clientHeaders) {
        if (cause == null) {
            return super.handleInternal(errorHeaders, errorPayload, null, clientHeaders);
        }

        Throwable origin = findOrigin(cause);
        ErrorCode errorCode = resolveErrorCode(cause, origin, clientHeaders);
        logError(errorCode, origin);

        errorHeaders.setMessage(errorCode.name());
        byte[] body = new byte[0];
        try {
            body = objectMapper.writeValueAsBytes(ApiResponse.error(errorCode, resolveMessage(errorCode)));
            errorHeaders.setContentType(MimeTypeUtils.APPLICATION_JSON);
        } catch (JsonProcessingException e) {
            // 여기서 예외가 나가면 ERROR 전송과 연결 종료가 모두 빠지므로 에러 코드만이라도 보낸다
            log.error("STOMP ERROR 본문 변환 실패: cause={}", e.getClass().getName());
        }
        return MessageBuilder.createMessage(body, errorHeaders.getMessageHeaders());
    }

    private ErrorCode resolveErrorCode(Throwable cause, Throwable origin, StompHeaderAccessor clientHeaders) {
        if (origin instanceof BusinessException businessException) {
            return businessException.getErrorCode();
        }
        if (clientHeaders == null) {
            // 헤더·본문 오류는 StompConversionException, 없는 명령·잘못된 content-type은 IllegalArgumentException이다
            return cause instanceof StompConversionException || cause instanceof IllegalArgumentException
                    ? ErrorCode.INVALID_REQUEST : ErrorCode.INTERNAL_SERVER_ERROR;
        }
        // Spring은 연결 전 요청과 중복 연결을 인터셉터보다 먼저, 세션 ID를 넣기 전에 IllegalStateException으로 막는다
        if (cause instanceof IllegalStateException && clientHeaders.getSessionId() == null) {
            return clientHeaders.getMessageType() == SimpMessageType.CONNECT
                    ? ErrorCode.INVALID_REQUEST : ErrorCode.UNAUTHORIZED;
        }
        return ErrorCode.INTERNAL_SERVER_ERROR;
    }

    // 인터셉터의 예외는 MessageDeliveryException 등으로 감싸져 오므로, BusinessException이나 가장 안쪽 원인을 찾는다
    private Throwable findOrigin(Throwable cause) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable current = cause;
        while (!(current instanceof BusinessException) && current.getCause() != null && visited.add(current)) {
            current = current.getCause();
        }
        return current;
    }

    // REST의 UNAUTHORIZED 문구와 달라 WebSocket 명세 문구로 바꾼다
    private String resolveMessage(ErrorCode errorCode) {
        return errorCode == ErrorCode.UNAUTHORIZED ? UNAUTHORIZED_MESSAGE : errorCode.getMessage();
    }

    // 예외 문구에는 토큰이 든 헤더 원문이 섞일 수 있어 에러 코드와 원인 종류만 남긴다
    private void logError(ErrorCode errorCode, Throwable origin) {
        if (errorCode == ErrorCode.INTERNAL_SERVER_ERROR) {
            log.error("STOMP 요청 처리 실패: code={}, cause={}", errorCode, origin.getClass().getName());
        } else {
            log.info("STOMP 요청 거절: code={}, cause={}", errorCode, origin.getClass().getName());
        }
    }
}
