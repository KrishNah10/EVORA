package com.evora.backend.api;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evora.backend.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * Full-stack verification of public catalogue rate limiting (burst 20 / 60 rpm) and independent
 * HTTP {@code Cache-Control} policies on battery specs (300 s) and stations (60 s).
 */
class PublicCatalogRateLimitIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    void batterySpecsAndStationsHaveIndependentCachePolicies() throws Exception {
        mvc.perform(get("/api/v1/battery-specs"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=300")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("public")));

        mvc.perform(get("/api/v1/stations?minLat=10&maxLat=11&minLon=70&maxLon=71"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=60")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("public")));
    }

    @Test
    void exceedingBurstLimitReturns429ProblemWithRetryAfterPerClientIp() throws Exception {
        String ipA = "203.0.113.50";
        String ipB = "203.0.113.51";

        for (int i = 0; i < 20; i++) {
            mvc.perform(get("/api/v1/battery-specs").with(req -> {
                        req.setRemoteAddr(ipA);
                        return req;
                    }))
                    .andExpect(status().isOk());
        }

        mvc.perform(get("/api/v1/stations?minLat=10&maxLat=11&minLon=70&maxLon=71").with(req -> {
                    req.setRemoteAddr(ipA);
                    return req;
                }))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "1"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("Too many requests"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(1));

        // Health endpoint is not subject to public catalogue limits.
        mvc.perform(get("/api/v1/health").with(req -> {
                    req.setRemoteAddr(ipA);
                    return req;
                }))
                .andExpect(status().isOk());

        // Different IP remains unthrottled.
        mvc.perform(get("/api/v1/battery-specs").with(req -> {
                    req.setRemoteAddr(ipB);
                    return req;
                }))
                .andExpect(status().isOk());
    }
}
