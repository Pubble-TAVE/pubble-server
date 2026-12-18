package com.pubble.pubble_server.global.config;

import com.pubble.pubble_server.global.auth.CurrentMemberId;
import com.pubble.pubble_server.global.auth.CurrentMemberIdArgumentResolver;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;

@Configuration
public class SwaggerConfig {

    private static final String SECURITY_SCHEME_NAME = "bearerAuth";

    static {
        // @CurrentMemberId 파라미터는 쿼리 파라미터로 노출하지 않는다 (아래에서 헤더로 대신 표시)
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

    // 임시: JWT 병합 전까지 @CurrentMemberId를 쓰는 API에 X-Member-Id 헤더 입력칸 추가
    @Bean
    public OperationCustomizer memberIdHeaderCustomizer() {
        return (operation, handlerMethod) -> {
            boolean usesMemberId = Arrays.stream(handlerMethod.getMethodParameters())
                    .anyMatch(parameter -> parameter.hasParameterAnnotation(CurrentMemberId.class));
            if (usesMemberId) {
                operation.addParametersItem(new HeaderParameter()
                        .name(CurrentMemberIdArgumentResolver.MEMBER_ID_HEADER)
                        .description("임시 요청자 회원 ID (JWT 도입 전 개발용)")
                        .required(true)
                        .schema(new IntegerSchema().format("int64")));
            }
            return operation;
        };
    }
}
