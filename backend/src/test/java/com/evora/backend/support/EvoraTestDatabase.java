package com.evora.backend.support;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Disposable PostgreSQL 17 database initialised exactly like a fresh local Docker volume from
 * {@code compose.yaml}: one login, {@code evora_app}, which runs Flyway and the application.
 * <p>
 * The container is independent of the developer's {@code evora-postgres-dev} container and volume.
 * The password is random per run and exists only in memory.
 */
public final class EvoraTestDatabase {

    public static final String APP_USER = "evora_app";

    private final PostgreSQLContainer container;
    private JdbcTemplate jdbc;

    private EvoraTestDatabase(PostgreSQLContainer container) {
        this.container = container;
    }

    public static EvoraTestDatabase start() {
        PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                .withDatabaseName("evora_it")
                .withUsername(APP_USER)
                .withPassword("it-" + UUID.randomUUID());
        container.start();
        return new EvoraTestDatabase(container);
    }

    public String jdbcUrl() {
        return container.getJdbcUrl();
    }

    public String password() {
        return container.getPassword();
    }

    /** JDBC URL of another database in the same container (e.g. one created for a migration-upgrade test). */
    public String jdbcUrlFor(String database) {
        return "jdbc:postgresql://%s:%d/%s".formatted(
                container.getHost(), container.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT), database);
    }

    /** A separate connection (outside the application pool) for fixtures and catalog assertions. */
    public synchronized JdbcTemplate jdbc() {
        if (jdbc == null) {
            jdbc = new JdbcTemplate(new SingleConnectionDataSource(
                    container.getJdbcUrl(), container.getUsername(), container.getPassword(), true));
        }
        return jdbc;
    }
}
