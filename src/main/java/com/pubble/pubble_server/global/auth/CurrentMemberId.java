package com.pubble.pubble_server.global.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// 요청한 회원 ID를 컨트롤러 파라미터로 받는다 (Long 타입만)
// 임시: 지금은 X-Member-Id 헤더 기준. JWT 도입 시 리졸버만 토큰 기준으로 교체
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentMemberId {
}
