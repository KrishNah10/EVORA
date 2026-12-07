package com.evora.backend.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Boots the real {@code dev} profile against a disposable PostgreSQL 17 container: Flyway applies
 * V1-V5 on startup and Hibernate validates the mappings ({@code ddl-auto: validate}), all as
 * {@code evora_app}, the same single login as the local Docker setup.
 * <p>
 * Dynamic properties have the highest precedence, so nothing from a developer's {@code .env} file
 * can redirect these tests to another database.
 */
@SpringBootTest
@ActiveProfiles("dev")
public abstract class AbstractPostgresIntegrationTest {

    protected static final EvoraTestDatabase DATABASE = EvoraTestDatabase.start();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::jdbcUrl);
        registry.add("spring.datasource.username", () -> EvoraTestDatabase.APP_USER);
        registry.add("spring.datasource.password", DATABASE::password);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
    }
}
