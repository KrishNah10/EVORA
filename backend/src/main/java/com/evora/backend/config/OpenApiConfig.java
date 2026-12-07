package com.evora.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI v1 contract metadata. The document is served at {@code /v3/api-docs} only where
 * {@code springdoc.api-docs.enabled=true} (the {@code dev} profile); the frontend generates its TypeScript
 * types from it.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    OpenAPI evoraOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("EVORA API")
                        .version("v1")
                        .description("Battery-aware EV journey planner API. Authenticate with an access token "
                                + "from the EVORA Keycloak realm. Errors use RFC 9457 problem details."))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
