package com.evora.backend.support;

import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Boots the real {@code dev} profile against a disposable PostgreSQL 17 container with the
 * production role model:
 * <ol>
 *   <li>Flyway runs as {@code evora_migrator} (owner of schema {@code evora});</li>
 *   <li>the privileged P001-local step then attaches {@code fk_user_profiles_auth_user};</li>
 *   <li>the application (Hibernate {@code ddl-auto: validate}, repositories) runs as the DML-only
 *       {@code evora_app_runtime}.</li>
 * </ol>
 * Dynamic properties have the highest precedence, so nothing from a developer's {@code .env} file
 * can redirect these tests to another database.
 */
@SpringBootTest
@ActiveProfiles("dev")
@Import(AbstractPostgresIntegrationTest.MigrationWithPrivilegedStep.class)
public abstract class AbstractPostgresIntegrationTest {

    protected static final EvoraTestDatabase DATABASE = EvoraTestDatabase.start();

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::jdbcUrl);
        registry.add("spring.datasource.username", () -> EvoraTestDatabase.RUNTIME);
        registry.add("spring.datasource.password", DATABASE::runtimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "4");
        registry.add("spring.flyway.user", () -> EvoraTestDatabase.MIGRATOR);
        registry.add("spring.flyway.password", DATABASE::migratorPassword);
        registry.add("spring.flyway.create-schemas", () -> "false");
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MigrationWithPrivilegedStep {

        @Bean
        FlywayMigrationStrategy migrateThenAttachAuthForeignKey() {
            return flyway -> {
                flyway.migrate();
                DATABASE.runSuperuserScript(EvoraTestDatabase.P001_LOCAL);
            };
        }
    }
}
