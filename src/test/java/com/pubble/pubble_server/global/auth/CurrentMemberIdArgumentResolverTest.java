package com.pubble.pubble_server.global.auth;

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

class CurrentMemberIdArgumentResolverTest {

    private final CurrentMemberIdArgumentResolver resolver = new CurrentMemberIdArgumentResolver();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void JWT_인증_회원_ID를_헤더보다_우선한다() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(7L, null, List.of())
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CurrentMemberIdArgumentResolver.MEMBER_ID_HEADER, "9");

        Long memberId = resolver.resolveArgument(parameter(), null, new ServletWebRequest(request), null);

        assertThat(memberId).isEqualTo(7L);
    }

    @Test
    void JWT_인증이_없으면_기존_헤더를_사용한다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(CurrentMemberIdArgumentResolver.MEMBER_ID_HEADER, "9");

        Long memberId = resolver.resolveArgument(parameter(), null, new ServletWebRequest(request), null);

        assertThat(memberId).isEqualTo(9L);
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
