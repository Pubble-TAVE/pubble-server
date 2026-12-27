package com.pubble.pubble_server.global.auth;

import com.pubble.pubble_server.global.exception.UnauthorizedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.ServletWebRequest;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CurrentMemberIdArgumentResolverTest {

    private final CurrentMemberIdArgumentResolver resolver = new CurrentMemberIdArgumentResolver();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void JWT로_인증된_회원_ID를_반환한다() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(7L, null, List.of())
        );
        MockHttpServletRequest request = new MockHttpServletRequest();

        Long memberId = resolver.resolveArgument(parameter(), null, new ServletWebRequest(request), null);

        assertThat(memberId).isEqualTo(7L);
    }

    @Test
    void JWT_인증이_없으면_UnauthorizedException() {
        ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest());

        assertThatThrownBy(() -> resolver.resolveArgument(parameter(), null, request, null))
                .isInstanceOf(UnauthorizedException.class);
    }

    private MethodParameter parameter() throws NoSuchMethodException {
        Method method = TestController.class.getDeclaredMethod("endpoint", Long.class);
        return new MethodParameter(method, 0);
    }

    private static class TestController {
        void endpoint(@CurrentMemberId Long memberId) {
        }
    }
}
