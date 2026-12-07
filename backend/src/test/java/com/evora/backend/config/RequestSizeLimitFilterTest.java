package com.evora.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evora.backend.config.RequestSizeLimitFilter.RequestBodyTooLargeException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Unit tests for the body cap, including a chunked body that declares no length. */
class RequestSizeLimitFilterTest {

    private final RequestSizeLimitFilter filter = new RequestSizeLimitFilter(16);

    @Test
    void declaredOversizedBodyIsRejectedWithoutReachingTheChain() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/journeys");
        request.setContent(new byte[17]);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain must not run");
        });
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString()).contains("\"status\":413").contains("16 bytes");
    }

    @Test
    void chunkedBodyIsCountedWhileReading() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/journeys") {
            @Override
            public long getContentLengthLong() {
                return -1;
            }

            @Override
            public int getContentLength() {
                return -1;
            }
        };
        request.setContent("x".repeat(40).getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> req.getInputStream().readAllBytes()))
                .isInstanceOf(RequestBodyTooLargeException.class);
    }

    @Test
    void bodiesWithinTheCapPassThroughUnchanged() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/journeys");
        request.setContent("{\"a\":1}".getBytes(StandardCharsets.UTF_8));
        byte[][] seen = new byte[1][];
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen[0] = req.getInputStream().readAllBytes());
        assertThat(new String(seen[0], StandardCharsets.UTF_8)).isEqualTo("{\"a\":1}");
    }
}
