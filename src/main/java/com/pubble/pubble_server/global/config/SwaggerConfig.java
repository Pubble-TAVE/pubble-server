package com.pubble.pubble_server.global.config;

import com.pubble.pubble_server.global.auth.CurrentMemberId;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

    private static final String SECURITY_SCHEME_NAME = "bearerAuth";

    static {
        // @CurrentMemberId 파라미터는 쿼리 파라미터로 노출하지 않는다 (JWT에서 꺼내는 값)
        SpringDocUtils.getConfig().addAnnotationsToIgnore(CurrentMemberId.class);
    }

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("Pubble API")
                        .description("Pubble 백엔드 API 명세서")
                        .version("v1"))
                // Swagger UI 우측 상단 Authorize 잠금버튼으로 JWT 토큰을 넣어 테스트할 수 있게 설정
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, new SecurityScheme()
                                .name(SECURITY_SCHEME_NAME)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
    }
}
