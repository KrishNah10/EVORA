package com.evora.backend.support;

import com.evora.backend.config.PublicCatalogRateLimitFilter;
import com.evora.backend.security.OidcJwtDecoders;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Full HTTP stack (real security filter chain, validation, error handling) over the disposable
 * PostgreSQL 17 database of {@link AbstractPostgresIntegrationTest}. Bearer tokens are verified by the
 * production decoder against an in-memory key ({@link TestJwt}).
 */
@AutoConfigureMockMvc
@Import(AbstractApiIntegrationTest.TestJwtDecoder.class)
public abstract class AbstractApiIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired(required = false)
    private PublicCatalogRateLimitFilter publicCatalogRateLimitFilter;

    @BeforeEach
    void resetRateLimitBuckets() {
        if (publicCatalogRateLimitFilter != null) {
            publicCatalogRateLimitFilter.resetBuckets();
        }
    }

    /** A new identity (token subject) that has never called the API. */
    protected static UUID newUser() {
        return UUID.randomUUID();
    }

    protected static String bearer(UUID userId) {
        return TestJwt.forUser(userId).bearer();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestJwtDecoder {

        @Bean
        @Primary
        JwtDecoder testJwtDecoder() {
            return OidcJwtDecoders.create(TestJwt.keys(), TestJwt.ISSUER, TestJwt.AUDIENCE);
        }
    }
}
