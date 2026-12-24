package com.pubble.pubble_server.global.config;

import com.pubble.pubble_server.global.security.JwtProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

// JWT 설정값을 타입 안전하게 등록한다
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {
}
