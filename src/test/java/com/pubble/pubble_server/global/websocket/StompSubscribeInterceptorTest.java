package com.pubble.pubble_server.global.websocket;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.exception.MeetingAccessDeniedException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.meeting.service.MeetingAccessValidator;
import com.pubble.pubble_server.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.security.Principal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class StompSubscribeInterceptorTest {

    private static final String SESSION_ID = "session-1";
    private static final Principal MEMBER = new UsernamePasswordAuthenticationToken(7L, null, List.of());

    @Mock
    private MeetingRepository meetingRepository;
    @Mock
    private MeetingAccessValidator meetingAccessValidator;
    @Mock
    private WebSocketErrorSender webSocketErrorSender;
    @InjectMocks
    private StompSubscribeInterceptor interceptor;

    @Test
    void 회의_멤버의_구독은_회의와_멤버를_확인하고_통과시킨다() {
        given(meetingRepository.findByIdAndDeletedAtIsNull(2L)).willReturn(Optional.of(mock(Meeting.class)));

        assertPassed(StompCommand.SUBSCRIBE, "/topic/meetings/2");

        verify(meetingAccessValidator).validateMember(2L, 7L);
    }

    @Test
    void 에러_경로_구독은_회의를_확인하지_않고_통과시킨다() {
        assertPassed(StompCommand.SUBSCRIBE, "/user/queue/errors");

        verifyNoInteractions(meetingRepository, meetingAccessValidator);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/topic/meetings/abc", "/topic/meetings/", "/topic/meetings/-1", "/topic/meetings/1.5", "/topic/meetings/ 1", "/topic/meetings/１",
            "/topic/meetings/9223372036854775808", "/topic/meetings/1/", "/topic/meetings/1/messages", "//topic/meetings/1", "/TOPIC/meetings/1",
            "/topic/meetings/*", "/topic/meetings/?", "/topic/meetings/{id}", "/topic/**", "/topic/*/1", "/**", "/queue/**",
            "/queue/errors", "/queue/errors-usersession-2", "/user/7/queue/errors", "/user/session-2/queue/errors", "/user/queue/errors/", "/user/queue/*",
            "/user/topic/meetings/1", "/app/meetings/1/messages", "/unknown", ""})
    void 허용하지_않은_경로는_조회_없이_INVALID_DESTINATION(String destination) {
        assertRejected(destination, MEMBER, ErrorCode.INVALID_DESTINATION);

        verifyNoInteractions(meetingRepository, meetingAccessValidator);
    }

    @Test
    void 경로가_없으면_INVALID_DESTINATION() {
        assertRejected(null, MEMBER, ErrorCode.INVALID_DESTINATION);
    }

    @Test
    void 사용자_정보가_없으면_경로보다_먼저_UNAUTHORIZED() {
        assertRejected("/topic/meetings/abc", null, ErrorCode.UNAUTHORIZED);

        verifyNoInteractions(meetingRepository, meetingAccessValidator);
    }

    @Test
    void 회의가_없으면_멤버를_확인하지_않고_MEETING_NOT_FOUND() {
        given(meetingRepository.findByIdAndDeletedAtIsNull(2L)).willReturn(Optional.empty());

        assertRejected("/topic/meetings/2", MEMBER, ErrorCode.MEETING_NOT_FOUND);

        verifyNoInteractions(meetingAccessValidator);
    }

    @Test
    void 회의_멤버가_아니면_MEETING_ACCESS_DENIED() {
        given(meetingRepository.findByIdAndDeletedAtIsNull(2L)).willReturn(Optional.of(mock(Meeting.class)));
        given(meetingAccessValidator.validateMember(2L, 7L)).willThrow(new MeetingAccessDeniedException());

        assertRejected("/topic/meetings/2", MEMBER, ErrorCode.MEETING_ACCESS_DENIED);
    }

    @Test
    void 조회_중_DB_오류는_예외_대신_INTERNAL_SERVER_ERROR() {
        given(meetingRepository.findByIdAndDeletedAtIsNull(2L)).willThrow(new DataAccessResourceFailureException("db down"));

        assertRejected("/topic/meetings/2", MEMBER, ErrorCode.INTERNAL_SERVER_ERROR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONNECT", "SEND", "UNSUBSCRIBE", "DISCONNECT"})
    void 구독이_아닌_요청은_검사하지_않는다(StompCommand command) {
        assertPassed(command, "/topic/meetings/abc");

        verifyNoInteractions(meetingRepository, meetingAccessValidator);
    }

    private void assertPassed(StompCommand command, String destination) {
        Message<?> message = message(command, destination, MEMBER);

        assertThat(interceptor.preSend(message, mock())).isSameAs(message);
        verifyNoInteractions(webSocketErrorSender);
    }

    private void assertRejected(String destination, Principal user, ErrorCode expected) {
        assertThat(interceptor.preSend(message(StompCommand.SUBSCRIBE, destination, user), mock())).isNull();
        verify(webSocketErrorSender).sendSubscribeError(SESSION_ID, destination, expected);
        verifyNoMoreInteractions(webSocketErrorSender);
    }

    private static Message<byte[]> message(StompCommand command, String destination, Principal user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setSessionId(SESSION_ID);
        accessor.setSubscriptionId("sub-0");
        accessor.setDestination(destination);
        accessor.setUser(user);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
