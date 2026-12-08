package com.evora.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Deterministic token-bucket tests for {@link PublicCatalogRateLimitFilter}. */
class PublicCatalogRateLimitFilterTest {

    private AtomicLong clockNanos;
    private PublicCatalogRateLimitFilter filter;

    @BeforeEach
    void setUp() {
        clockNanos = new AtomicLong(1_000_000_000L);
        filter = new PublicCatalogRateLimitFilter(true, 60, 20, clockNanos::get);
    }

    @Test
    void allowsBurstOfTwentyThenRejectsWith429AndRetryAfterUntilRefill() throws Exception {
        for (int i = 0; i < 20; i++) {
            MockHttpServletResponse res = invokeGet("/api/v1/battery-specs", "198.51.100.10");
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletResponse limited = invokeGet("/api/v1/battery-specs", "198.51.100.10");
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getContentType()).contains(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        assertThat(limited.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
        assertThat(limited.getContentAsString()).contains("\"status\":429").contains("\"retryAfterSeconds\":1");

        // Independent IP has its own bucket.
        MockHttpServletResponse otherIp = invokeGet("/api/v1/stations", "198.51.100.11");
        assertThat(otherIp.getStatus()).isEqualTo(200);

        // Advance clock by 1 second -> 1 token refills (60/min sustained rate).
        clockNanos.addAndGet(Duration.ofSeconds(1).toNanos());
        MockHttpServletResponse afterRefill = invokeGet("/api/v1/battery-specs", "198.51.100.10");
        assertThat(afterRefill.getStatus()).isEqualTo(200);
    }

    @Test
    void ignoresNonCatalogRoutesAndNonGetMethodsAndDoesNotTrustXForwardedFor() throws Exception {
        for (int i = 0; i < 25; i++) {
            MockHttpServletRequest postReq = post("/api/v1/battery-specs").buildRequest(null);
            postReq.setRemoteAddr("198.51.100.20");
            MockHttpServletResponse postRes = new MockHttpServletResponse();
            filter.doFilter(postReq, postRes, new MockFilterChain());
            assertThat(postRes.getStatus()).isEqualTo(200);

            assertThat(invokeGet("/api/v1/health", "198.51.100.20").getStatus()).isEqualTo(200);
            assertThat(invokeGet("/api/v1/vehicles", "198.51.100.20").getStatus()).isEqualTo(200);
            assertThat(invokeGet("/api/v1/battery-specs/nested/extra", "198.51.100.20").getStatus()).isEqualTo(200);
            assertThat(invokeGet("/api/v1/stations/nested/extra", "198.51.100.20").getStatus()).isEqualTo(200);
            assertThat(invokeGet("/api/v1/battery-specs/", "198.51.100.20").getStatus()).isEqualTo(200);
            assertThat(invokeGet("/actuator/health", "198.51.100.20").getStatus()).isEqualTo(200);
            assertThat(invokeGet("/v3/api-docs", "198.51.100.20").getStatus()).isEqualTo(200);
        }

        // Changing X-Forwarded-For with the same remoteAddr does not bypass the per-IP limit.
        for (int i = 0; i < 20; i++) {
            MockHttpServletRequest req = get("/api/v1/stations").buildRequest(null);
            req.setRemoteAddr("198.51.100.30");
            req.addHeader("X-Forwarded-For", "192.0.2." + i);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertThat(res.getStatus()).isEqualTo(200);
        }
        MockHttpServletRequest spoofed = get("/api/v1/stations").buildRequest(null);
        spoofed.setRemoteAddr("198.51.100.30");
        spoofed.addHeader("X-Forwarded-For", "192.0.2.250");
        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(spoofed, blocked, new MockFilterChain());
        assertThat(blocked.getStatus()).isEqualTo(429);
    }

    private MockHttpServletResponse invokeGet(String uri, String remoteAddr) throws Exception {
        MockHttpServletRequest req = get(uri).buildRequest(null);
        req.setRemoteAddr(remoteAddr);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        return res;
    }
}
