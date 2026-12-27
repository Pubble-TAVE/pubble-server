package com.pubble.pubble_server.support;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

// Controller 테스트용 인증. JWT 필터가 저장하는 것과 같은 형태(회원 ID)의 인증 정보를 요청에 넣는다
public final class TestAuthentication {

    private TestAuthentication() {
    }

    public static RequestPostProcessor member(Long memberId) {
        return authentication(new UsernamePasswordAuthenticationToken(memberId, null, List.of()));
    }
}
