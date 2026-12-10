package com.evora.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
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
    private static final Set<String> PUBLIC_GET_PATHS = Set.of(
            "/api/v1/battery-specs",
            "/api/v1/battery-specs/{specId}",
            "/api/v1/stations",
            "/api/v1/stations/{stationId}");

    @Bean
    OpenAPI evoraOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("EVORA API")
                        .version("v1")
                        .description("Battery-aware EV journey planner API. Authenticate with an access token "
                                + "from the EVORA Keycloak realm for user-owned resources. The public catalogue "
                                + "GET endpoints (battery specs, stations, nearby stations) are anonymous and ignore "
                                + "Authorization headers. Errors use "
                                + "RFC 9457 problem details."))
                .components(new Components().addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }

    /** Marks public GET endpoints with an explicit empty security list ({@code security: []}). */
    @Bean
    OpenApiCustomizer publicGetSecurityCustomizer() {
        return openApi -> {
            if (openApi.getPaths() == null) {
                return;
            }
            for (String publicPath : PUBLIC_GET_PATHS) {
                PathItem item = openApi.getPaths().get(publicPath);
                if (item != null && item.getGet() != null) {
                    item.getGet().setSecurity(List.of());
                }
            }
        };
    }
}
