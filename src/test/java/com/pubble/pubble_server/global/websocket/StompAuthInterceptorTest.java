package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.global.exception.BusinessException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import com.pubble.pubble_server.global.security.JwtProperties;
import com.pubble.pubble_server.global.security.JwtTokenProvider;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.InvalidKeyException;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompDecoder;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class StompAuthInterceptorTest {

    private static final String SECRET = "pubble-jwt-test-secret-key-must-be-at-least-32-bytes";
    private static final String OTHER_SECRET = "another-jwt-test-secret-key-at-least-32-bytes";
    private static final Long MEMBER_ID = 7L;

    private final JwtTokenProvider jwtTokenProvider = provider(SECRET, 60_000L);

    // 연결 하나의 상태. Spring이 연결마다 넣어 주는 세션 속성과 등록된 사용자를 흉내 낸다
    private final Map<String, Object> sessionAttributes = new HashMap<>();
    private Principal registeredUser;

    // 인터셉터를 통과해 브로커·핸들러까지 전달된 메시지
    private final List<Message<?>> delivered = new ArrayList<>();

    @Mock
    private MemberRepository memberRepository;

    private StompAuthInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new StompAuthInterceptor(jwtTokenProvider, memberRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONNECT", "STOMP"})
    void 정상_토큰이면_회원_ID를_사용자로_등록하고_연결을_전달한다(String command) {
        givenActiveMember();

        boolean sent = send(connectFrame(command, accessToken()));

        assertThat(sent).isTrue();
        assertThat(delivered).hasSize(1);
        assertThat(registeredUser.getName()).isEqualTo("7");
        verify(memberRepository).findByIdAndDeletedAtIsNull(MEMBER_ID);
        verifyNoMoreInteractions(memberRepository);
    }

    @Test
    void 클라이언트가_보낸_회원_ID는_사용하지_않는다() {
        givenActiveMember();

        send("CONNECT\naccept-version:1.2\nuser-name:99\nlogin:99\nmemberId:99\nAuthorization:Bearer "
                + accessToken() + "\n\n\0");

        assertThat(registeredUser.getName()).isEqualTo("7");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.2", "1.2,1.1,1.0", "1.0,1.1,1.2"})
    void accept_version에_1_2가_있으면_연결한다(String versions) {
        givenActiveMember();

        assertThat(send("CONNECT\naccept-version:" + versions + "\nAuthorization:Bearer " + accessToken() + "\n\n\0")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "accept-version:1.1,1.0\n", "accept-version:\n", "accept-version:12\n", "accept-version:2.0\n"})
    void accept_version에_1_2가_없으면_토큰을_확인하기_전에_INVALID_REQUEST(String versionHeader) {
        assertRejected("CONNECT\n" + versionHeader + "\n\0", ErrorCode.INVALID_REQUEST);
        assertRejected("CONNECT\n" + versionHeader + "Authorization:Bearer " + accessToken() + "\n\n\0", ErrorCode.INVALID_REQUEST);
        verifyNoInteractions(memberRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Authorization:\n", "Authorization:Bearer\n", "Authorization:Bearer \n", "Authorization:Bearer   \n",
            "Authorization:Basic dXNlcjpwYXNz\n", "Authorization:bearer token\n", "Authorization:Bearertoken\n", "Authorization:token\n", "Authorization: Bearer token\n"})
    void 인증_헤더가_없거나_Bearer_형식이_아니면_UNAUTHORIZED(String authorizationHeader) {
        assertRejected("CONNECT\naccept-version:1.2\n" + authorizationHeader + "\n\0", ErrorCode.UNAUTHORIZED);
        assertRejected("STOMP\naccept-version:1.2\n" + authorizationHeader + "\n\0", ErrorCode.UNAUTHORIZED);
        verifyNoInteractions(memberRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONNECT", "STOMP"})
    void 만료된_토큰이면_TOKEN_EXPIRED(String command) {
        assertRejected(connectFrame(command, provider(SECRET, -1_000L).createAccessToken(MEMBER_ID)), ErrorCode.TOKEN_EXPIRED);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void 서명이_다르면_만료_여부와_관계없이_INVALID_TOKEN() {
        assertRejected(connectFrame("CONNECT", provider(OTHER_SECRET, 60_000L).createAccessToken(MEMBER_ID)), ErrorCode.INVALID_TOKEN);
        assertRejected(connectFrame("CONNECT", provider(OTHER_SECRET, -1_000L).createAccessToken(MEMBER_ID)), ErrorCode.INVALID_TOKEN);
        assertRejected(connectFrame("CONNECT", accessToken() + "tampered"), ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(memberRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-jwt", "a.b.c", "a.b.c.d.e", "..", "....", "!!.??.**", " leading-space", "two words"})
    void JWT_형식이_아니면_INVALID_TOKEN(String token) {
        assertRejected(connectFrame("CONNECT", token), ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void 액세스_토큰이_아니면_INVALID_TOKEN() {
        assertRejected(connectFrame("CONNECT", jwtTokenProvider.createRefreshToken(MEMBER_ID)), ErrorCode.INVALID_TOKEN);
        assertRejected(connectFrame("CONNECT", tokenOf("7", null)), ErrorCode.INVALID_TOKEN);
        assertRejected(connectFrame("CONNECT", tokenOf("7", "other")), ErrorCode.INVALID_TOKEN);
        assertRejected(connectFrame("CONNECT", tokenOf("7", 1)), ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void 토큰의_회원_ID가_없거나_숫자가_아니면_INVALID_TOKEN() {
        assertRejected(connectFrame("CONNECT", tokenOf(null, "access")), ErrorCode.INVALID_TOKEN);
        assertRejected(connectFrame("CONNECT", tokenOf("abc", "access")), ErrorCode.INVALID_TOKEN);
        assertRejected(connectFrame("CONNECT", tokenOf("99999999999999999999", "access")), ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(memberRepository);
    }

    // getMemberId()는 토큰을 다시 해석하므로 첫 확인 직후 만료될 수 있다
    @Test
    void 회원_ID를_꺼낼_때_발생한_토큰_오류도_구분한다() {
        JwtTokenProvider mockProvider = mock(JwtTokenProvider.class);
        given(mockProvider.isAccessToken("token")).willReturn(true);
        given(mockProvider.getMemberId("token"))
                .willThrow(new ExpiredJwtException(null, null, "expired"))
                .willThrow(new MalformedJwtException("malformed"));
        interceptor = new StompAuthInterceptor(mockProvider, memberRepository);

        assertRejected(connectFrame("CONNECT", "token"), ErrorCode.TOKEN_EXPIRED);
        assertRejected(connectFrame("CONNECT", "token"), ErrorCode.INVALID_TOKEN);
        verifyNoInteractions(memberRepository);
    }

    @Test
    void 없거나_탈퇴한_회원이면_MEMBER_NOT_FOUND() {
        given(memberRepository.findByIdAndDeletedAtIsNull(MEMBER_ID)).willReturn(Optional.empty());

        assertRejected(connectFrame("CONNECT", accessToken()), ErrorCode.MEMBER_NOT_FOUND);
    }

    @Test
    void 서버의_JWT_키_설정_오류는_토큰_오류로_바꾸지_않는다() {
        interceptor = new StompAuthInterceptor(provider("short-key", 60_000L), memberRepository);

        assertThatThrownBy(() -> interceptor.preSend(message(connectFrame("CONNECT", accessToken())), mock()))
                .isInstanceOf(InvalidKeyException.class);
        assertThat(registeredUser).isNull();
    }

    @Test
    void 회원_조회_중_DB_오류는_토큰_오류로_바꾸지_않는다() {
        given(memberRepository.findByIdAndDeletedAtIsNull(any())).willThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> interceptor.preSend(message(connectFrame("CONNECT", accessToken())), mock()))
                .isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(registeredUser).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SEND\ndestination:/app/meetings/1/messages\n\n{}\0", "SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0",
            "UNSUBSCRIBE\nid:1\n\n\0"})
    void 연결_인증_전의_요청은_UNAUTHORIZED(String frame) {
        assertRejected(frame, ErrorCode.UNAUTHORIZED);
    }

    // HTTP 접속 때 Authorization을 보내면 STOMP 인증 전에도 사용자가 들어 있다
    @Test
    void HTTP_접속_사용자만_있으면_인증된_것으로_보지_않는다() {
        registeredUser = new UsernamePasswordAuthenticationToken(MEMBER_ID, null, List.of());

        assertThatThrownBy(() -> interceptor.preSend(message("SEND\ndestination:/topic/meetings/1\n\n{}\0"), mock()))
                .asInstanceOf(type(BusinessException.class))
                .extracting(BusinessException::getErrorCode).isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void 인증에_실패한_연결은_이후_요청도_UNAUTHORIZED() {
        assertRejected(connectFrame("CONNECT", "not-a-jwt"), ErrorCode.INVALID_TOKEN);
        assertRejected("SEND\ndestination:/topic/meetings/1\n\n{}\0", ErrorCode.UNAUTHORIZED);
    }

    @ParameterizedTest
    @CsvSource({
            "SEND, /app/meetings/1", "SEND, /app/meetings/abc/messages", "SEND, /topic/meetings/1", "SEND, /queue/errors",
            "SEND, /user/7/queue/errors", "SEND, /unknown", "MESSAGE, /topic/meetings/1"
    })
    void 인증_후의_허용되지_않은_전송은_오류_없이_전달만_막는다(String command, String destination) {
        connect();

        boolean sent = send(command + "\nid:1\ndestination:" + destination + "\n\n\0");

        assertThat(sent).isFalse();
        assertThat(delivered).isEmpty();
        assertThat(registeredUser.getName()).isEqualTo("7");
    }

    // 경로와 회의 멤버 여부는 StompSubscribeInterceptor가 이어서 검사한다
    @Test
    void 인증_후의_구독은_다음_검사로_넘긴다() {
        connect();

        assertThat(send("SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0")).isTrue();
        assertThat(delivered).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/app/meetings/1/messages", "/app/meetings/1/read"})
    void 인증_후의_메시지_전송과_읽음은_전달한다(String destination) {
        connect();

        assertThat(send("SEND\ndestination:" + destination + "\n\n{}\0")).isTrue();
        assertThat(delivered).hasSize(1);
    }

    @Test
    void 인증_후에는_토큰과_회원을_다시_확인하지_않는다() {
        JwtTokenProvider mockProvider = mock(JwtTokenProvider.class);
        given(mockProvider.isAccessToken("token")).willReturn(true);
        given(mockProvider.getMemberId("token")).willReturn(MEMBER_ID);
        interceptor = new StompAuthInterceptor(mockProvider, memberRepository);
        givenActiveMember();
        send(connectFrame("CONNECT", "token"));

        send("SEND\ndestination:/app/meetings/1/messages\n\n{}\0");
        send("SUBSCRIBE\nid:1\ndestination:/topic/meetings/1\n\n\0");

        verify(mockProvider, times(1)).isAccessToken("token");
        verify(mockProvider, times(1)).getMemberId("token");
        verify(memberRepository, times(1)).findByIdAndDeletedAtIsNull(MEMBER_ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONNECT", "STOMP"})
    void 이미_인증된_연결에서_다시_연결하면_INVALID_REQUEST(String command) {
        connect();

        assertThatThrownBy(() -> interceptor.preSend(message(connectFrame(command, accessToken())), mock()))
                .asInstanceOf(type(BusinessException.class))
                .extracting(BusinessException::getErrorCode).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "DISCONNECT\nreceipt:1\n\n\0"})
    void heart_beat와_DISCONNECT는_그대로_전달한다(String frame) {
        connect();

        assertThat(send(frame)).isTrue();
        assertThat(delivered).hasSize(1);
    }

    // 인증에 실패한 연결이 닫힐 때도 Spring이 DISCONNECT를 보내 자원을 정리한다
    @Test
    void 인증되지_않은_연결의_정리용_DISCONNECT도_전달한다() {
        assertThat(send("DISCONNECT\n\n\0")).isTrue();
    }

    private void connect() {
        givenActiveMember();
        send(connectFrame("CONNECT", accessToken()));
        delivered.clear();
    }

    private void givenActiveMember() {
        given(memberRepository.findByIdAndDeletedAtIsNull(MEMBER_ID))
                .willReturn(Optional.of(Member.create("member@pubble.com", "encoded-password", "퍼블이")));
    }

    private String accessToken() {
        return jwtTokenProvider.createAccessToken(MEMBER_ID);
    }

    private void assertRejected(String frame, ErrorCode expected) {
        assertThatThrownBy(() -> interceptor.preSend(message(frame), mock()))
                .asInstanceOf(type(BusinessException.class))
                .extracting(BusinessException::getErrorCode).isEqualTo(expected);
        assertThat(registeredUser).isNull();
    }

    // 실제 메시지 채널에 인터셉터를 붙여, 막힌 메시지가 뒤로 전달되지 않는지까지 확인한다
    private boolean send(String frame) {
        ExecutorSubscribableChannel channel = new ExecutorSubscribableChannel();
        channel.addInterceptor(interceptor);
        channel.subscribe(delivered::add);
        return channel.send(message(frame));
    }

    private Message<byte[]> message(String frame) {
        Message<byte[]> message = new StompDecoder().decode(ByteBuffer.wrap(frame.getBytes(StandardCharsets.UTF_8))).get(0);
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        accessor.setSessionId("session-1");
        accessor.setSessionAttributes(sessionAttributes);
        accessor.setUser(registeredUser);
        accessor.setUserChangeCallback(user -> registeredUser = user);
        return message;
    }

    private static String connectFrame(String command, String token) {
        return command + "\naccept-version:1.2\nAuthorization:Bearer " + token + "\n\n\0";
    }

    private static JwtTokenProvider provider(String secret, long accessExpiration) {
        return new JwtTokenProvider(new JwtProperties(secret, new JwtProperties.Expiration(accessExpiration, 120_000L)));
    }

    private static String tokenOf(String subject, Object tokenType) {
        return Jwts.builder().subject(subject).claim("tokenType", tokenType).claim("jti", "test")
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
}
