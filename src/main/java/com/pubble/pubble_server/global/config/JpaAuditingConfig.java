package com.pubble.pubble_server.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

// @CreatedDate, @LastModifiedDate 자동 입력을 켬
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
