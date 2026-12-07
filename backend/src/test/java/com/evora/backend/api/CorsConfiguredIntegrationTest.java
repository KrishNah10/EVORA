package com.evora.backend.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/** Browser clients are allowed only from the exact origins in {@code evora.security.cors.allowed-origins}. */
@TestPropertySource(properties = "evora.security.cors.allowed-origins=https://app.evora.test")
class CorsConfiguredIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    void configuredOriginMayCallTheApi() throws Exception {
        mvc.perform(options("/api/v1/vehicles")
                        .header(HttpHeaders.ORIGIN, "https://app.evora.test")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://app.evora.test"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));

        mvc.perform(get("/api/v1/vehicles")
                        .header(HttpHeaders.ORIGIN, "https://app.evora.test")
                        .header(HttpHeaders.AUTHORIZATION, bearer(newAuthUser())))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://app.evora.test"));
    }

    @Test
    void otherOriginsAreRefused() throws Exception {
        mvc.perform(options("/api/v1/vehicles")
                        .header(HttpHeaders.ORIGIN, "https://app.evora.test.attacker.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
