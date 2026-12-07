package com.evora.backend.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.config.RequestSizeLimitFilter;
import com.evora.backend.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** The 1 MiB request-body cap applies before authentication and parsing, with a 413 problem body. */
class RequestSizeLimitIntegrationTest extends AbstractApiIntegrationTest {

    private static final String OVERSIZED = "{\"records\": [\"" + "x".repeat((int) RequestSizeLimitFilter.DEFAULT_MAX_BYTES) + "\"]}";

    @Test
    void oversizedBodiesAreRefusedWith413EvenWhenAuthenticated() throws Exception {
        mvc.perform(post("/api/v1/battery-records").header(HttpHeaders.AUTHORIZATION, bearer(newUser()))
                        .contentType(MediaType.APPLICATION_JSON).content(OVERSIZED))
                .andExpect(status().isContentTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.title").value("Payload too large"));
    }

    @Test
    void oversizedBodiesAreRefusedBeforeAuthentication() throws Exception {
        mvc.perform(post("/api/v1/journeys").contentType(MediaType.APPLICATION_JSON).content(OVERSIZED))
                .andExpect(status().isContentTooLarge());
    }
}
