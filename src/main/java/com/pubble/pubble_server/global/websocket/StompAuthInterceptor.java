package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.domain.member.exception.MemberNotFoundException;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.exception.InvalidStompRequestException;
import com.pubble.pubble_server.global.exception.InvalidTokenException;
import com.pubble.pubble_server.global.exception.TokenExpiredException;
import com.pubble.pubble_server.global.exception.UnauthorizedException;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.InvalidKeyException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

// STOMP 연결(CONNECT /ws)에서 JWT와 회원을 확인하고, 인증 상태에 따라 이후 요청을 막는다
@Component
@RequiredArgsConstructor
public class StompAuthInterceptor implements ChannelInterceptor {

    private static final String STOMP_VERSION = "1.2";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String AUTHENTICATED_ATTRIBUTE = StompAuthInterceptor.class.getName() + ".AUTHENTICATED";
    private static final Pattern ALLOWED_SEND_DESTINATION = Pattern.compile("/app/meetings/\\d+/(messages|read)");

    private final JwtTokenProvider jwtTokenProvider;
    private final MemberRepository memberRepository;

    // 클라이언트가 보낸 STOMP 메시지가 브로커·핸들러에 전달되기 전에 호출된다. null을 반환하면 전달이 멈춘다
    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        SimpMessageType messageType = SimpMessageHeaderAccessor.getMessageType(message.getHeaders());
        // DISCONNECT는 인증에 실패한 연결을 Spring이 정리할 때도 지나가므로 막지 않는다
        if (messageType == SimpMessageType.HEARTBEAT || messageType == SimpMessageType.DISCONNECT) {
            return message;
        }
        // STOMP 명령도 CONNECT와 같은 타입이라 똑같이 인증된다
        if (messageType == SimpMessageType.CONNECT) {
            authenticate(message);
            return message;
        }
        if (!isAuthenticated(message)) {
            throw new UnauthorizedException();
        }
        // 메시지 전송(WS-2)과 읽음(WS-4)만 통과시킨다. 나머지 경로를 열면 브로커(/topic)로 직접 보내 저장 없이 방에 뿌릴 수 있다
        if (messageType == SimpMessageType.MESSAGE && !isAllowedSend(message)) {
            return null;
        }
        // 임시: 구독 권한 검사(WS-3)와 에러 전달(WS-5)이 없어 응답 없이 버린다. 그대로 전달하면 다른 회의를 구독할 수 있다
        if (messageType == SimpMessageType.SUBSCRIBE) {
            return null;
        }
        return message;
    }

    private boolean isAllowedSend(Message<?> message) {
        // 메시지가 어디로 가는지
        String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
        // 주소가 있고 허용한 모양과 똑같으면 true
        return destination != null && ALLOWED_SEND_DESTINATION.matcher(destination).matches();
    }

    // 버전 → 토큰 → 회원 순서로 확인한 뒤, 이 연결의 사용자로 회원 ID를 등록한다
    private void authenticate(Message<?> message) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        // 1.2가 없는데 통과시키면 Spring이 CONNECTED를 보내지 못해 클라이언트가 응답 없이 기다리게 된다
        if (isAuthenticated(message) || !accessor.getAcceptVersion().contains(STOMP_VERSION)) {
            throw new InvalidStompRequestException();
        }

        Long memberId = extractMemberId(resolveToken(accessor));
        memberRepository.findByIdAndDeletedAtIsNull(memberId).orElseThrow(MemberNotFoundException::new);

        accessor.setUser(new UsernamePasswordAuthenticationToken(memberId, null, List.of()));
        accessor.getSessionAttributes().put(AUTHENTICATED_ATTRIBUTE, true);
    }

    private String resolveToken(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX) || header.substring(BEARER_PREFIX.length()).isBlank()) {
            throw new UnauthorizedException();
        }
        return header.substring(BEARER_PREFIX.length());
    }

    private Long extractMemberId(String token) {
        try {
            if (!jwtTokenProvider.isAccessToken(token)) {
                throw new InvalidTokenException();
            }
            return jwtTokenProvider.getMemberId(token);
        } catch (ExpiredJwtException e) {
            throw new TokenExpiredException();
        } catch (InvalidKeyException e) {
            // JwtException에 속하지만 토큰이 아니라 서버의 JWT 키 설정 오류다
            throw e;
        } catch (JwtException | NumberFormatException e) {
            throw new InvalidTokenException();
        }
    }

    // HTTP 접속 때 JWT 필터가 사용자를 넣을 수 있어, 사용자 유무가 아니라 STOMP 인증을 마쳤다는 표시로 판단한다
    private boolean isAuthenticated(Message<?> message) {
        Map<String, Object> attributes = SimpMessageHeaderAccessor.getSessionAttributes(message.getHeaders());
        return attributes != null && attributes.containsKey(AUTHENTICATED_ATTRIBUTE);
    }
}
