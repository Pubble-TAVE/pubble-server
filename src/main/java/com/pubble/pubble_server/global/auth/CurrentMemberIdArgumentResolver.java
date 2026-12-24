package com.pubble.pubble_server.global.auth;

import com.pubble.pubble_server.global.exception.UnauthorizedException;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

// @CurrentMemberId 파라미터에 JWT 요청자 회원 ID를 넣는다
public class CurrentMemberIdArgumentResolver implements HandlerMethodArgumentResolver {

    public static final String MEMBER_ID_HEADER = "X-Member-Id";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentMemberId.class)
                && Long.class.equals(parameter.getParameterType());
    }

    @Override
    public Long resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getPrincipal() instanceof Long memberId) {
            return memberId;
        }

        // 임시: 기존 회의 API와 테스트가 JWT로 전환될 때까지 X-Member-Id를 지원한다
        String header = webRequest.getHeader(MEMBER_ID_HEADER);
        if (header == null || header.isBlank()) {
            throw new UnauthorizedException();
        }
        try {
            long memberId = Long.parseLong(header.trim());
            if (memberId <= 0) {
                throw new UnauthorizedException();
            }
            return memberId;
        } catch (NumberFormatException e) {
            throw new UnauthorizedException();
        }
    }
}
