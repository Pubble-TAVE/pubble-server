package com.pubble.pubble_server.global.auth;

import com.pubble.pubble_server.global.exception.UnauthorizedException;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

// @CurrentMemberId 파라미터에 요청자 회원 ID를 넣는다
// 임시: 회원 파트 JWT 병합 전까지 X-Member-Id 헤더를 그대로 믿는다. 누구나 위조 가능하므로 개발 테스트용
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
