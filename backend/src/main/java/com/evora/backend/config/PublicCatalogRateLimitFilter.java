package com.evora.backend.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Per-IP in-process token-bucket rate limiter protecting public read-only catalogue endpoints
 * ({@code GET /api/v1/battery-specs*}, {@code GET /api/v1/stations*}).
 * <p>
 * Deployment limitation: state is held in JVM memory and applies per backend instance. Multi-instance
 * deployments require an external distributed rate limiter at the ingress/gateway layer.
 * Client IP is taken strictly from {@link HttpServletRequest#getRemoteAddr()} so untrusted
 * {@code X-Forwarded-For} headers cannot bypass limits.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class PublicCatalogRateLimitFilter extends OncePerRequestFilter {

    public static final int DEFAULT_REQUESTS_PER_MINUTE = 60;
    public static final int DEFAULT_BURST_CAPACITY = 20;
    static final int MAX_TRACKED_IPS = 10_000;
    private static final long STALE_BUCKET_NANOS = Duration.ofMinutes(10).toNanos();
    private static final long MINUTE_NANOS = Duration.ofMinutes(1).toNanos();

    private final boolean enabled;
    private final int requestsPerMinute;
    private final int burstCapacity;
    private final double refillPerNano;
    private final LongSupplier nanoClock;
    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    @Autowired
    public PublicCatalogRateLimitFilter(
            @Value("${evora.rate-limit.public-catalog.enabled:true}") boolean enabled,
            @Value("${evora.rate-limit.public-catalog.requests-per-minute:" + DEFAULT_REQUESTS_PER_MINUTE + "}")
            int requestsPerMinute,
            @Value("${evora.rate-limit.public-catalog.burst-capacity:" + DEFAULT_BURST_CAPACITY + "}")
            int burstCapacity) {
        this(enabled, requestsPerMinute, burstCapacity, System::nanoTime);
    }

    PublicCatalogRateLimitFilter(
            boolean enabled, int requestsPerMinute, int burstCapacity, LongSupplier nanoClock) {
        if (requestsPerMinute <= 0) {
            throw new IllegalArgumentException("evora.rate-limit.public-catalog.requests-per-minute must be positive");
        }
        if (burstCapacity <= 0) {
            throw new IllegalArgumentException("evora.rate-limit.public-catalog.burst-capacity must be positive");
        }
        this.enabled = enabled;
        this.requestsPerMinute = requestsPerMinute;
        this.burstCapacity = burstCapacity;
        this.refillPerNano = (double) requestsPerMinute / MINUTE_NANOS;
        this.nanoClock = nanoClock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!enabled || !HttpMethod.GET.matches(request.getMethod())) {
            return true;
        }
        return !isPublicCatalogPath(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long now = nanoClock.getAsLong();
        if (buckets.size() > MAX_TRACKED_IPS) {
            evictStaleBuckets(now);
        }
        String clientKey = clientIp(request);
        TokenBucket bucket = buckets.computeIfAbsent(clientKey, k -> new TokenBucket(burstCapacity, now));
        long retryAfterSeconds = bucket.tryAcquire(now, burstCapacity, refillPerNano, requestsPerMinute);
        if (retryAfterSeconds > 0) {
            writeTooManyRequests(response, retryAfterSeconds, request.getRequestURI());
            return;
        }
        chain.doFilter(request, response);
    }

    /** Clears in-memory buckets (intended for integration test isolation between independent test cases). */
    public void resetBuckets() {
        buckets.clear();
    }

    static boolean isPublicCatalogPath(String uri) {
        if (uri == null) {
            return false;
        }
        return "/api/v1/battery-specs".equals(uri)
                || uri.startsWith("/api/v1/battery-specs/")
                || "/api/v1/stations".equals(uri)
                || uri.startsWith("/api/v1/stations/");
    }

    private static String clientIp(HttpServletRequest request) {
        String addr = request.getRemoteAddr();
        return addr == null || addr.isBlank() ? "unknown" : addr;
    }

    private void evictStaleBuckets(long now) {
        Iterator<Map.Entry<String, TokenBucket>> iterator = buckets.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, TokenBucket> entry = iterator.next();
            if (now - entry.getValue().lastSeenNanos() > STALE_BUCKET_NANOS) {
                iterator.remove();
            }
        }
        if (buckets.size() > MAX_TRACKED_IPS) {
            buckets.clear();
        }
    }

    private static void writeTooManyRequests(
            HttpServletResponse response, long retryAfterSeconds, String instanceUri) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        String safeInstance = instanceUri == null ? "/api/v1" : instanceUri.replace("\"", "\\\"");
        String json = """
                {"type":"https://evora.app/problems/rate-limit-exceeded",\
                "title":"Too many requests",\
                "status":429,\
                "detail":"Public catalog rate limit exceeded. Wait before retrying.",\
                "instance":"%s",\
                "retryAfterSeconds":%d}""".formatted(safeInstance, retryAfterSeconds);
        response.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
    }

    private static final class TokenBucket {
        private double tokens;
        private long lastRefillNanos;
        private volatile long lastSeenNanos;

        TokenBucket(int initialTokens, long now) {
            this.tokens = initialTokens;
            this.lastRefillNanos = now;
            this.lastSeenNanos = now;
        }

        long lastSeenNanos() {
            return lastSeenNanos;
        }

        synchronized long tryAcquire(long now, int capacity, double refillPerNano, int requestsPerMinute) {
            lastSeenNanos = now;
            long elapsed = Math.max(0L, now - lastRefillNanos);
            if (elapsed > 0L) {
                tokens = Math.min(capacity, tokens + elapsed * refillPerNano);
                lastRefillNanos = now;
            }
            if (tokens >= 1.0d) {
                tokens -= 1.0d;
                return 0L;
            }
            double tokensMissing = 1.0d - tokens;
            double secondsNeeded = tokensMissing / (requestsPerMinute / 60.0d);
            return Math.max(1L, (long) Math.ceil(secondsNeeded));
        }
    }
}
