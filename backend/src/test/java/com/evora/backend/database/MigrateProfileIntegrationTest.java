package com.evora.backend.database;

import static com.evora.backend.support.EvoraTestDatabase.MIGRATOR;
import static com.evora.backend.support.EvoraTestDatabase.RUNTIME;
import static org.assertj.core.api.Assertions.assertThat;

import com.evora.backend.EvoraBackendApplication;
import com.evora.backend.support.EvoraTestDatabase;
import jakarta.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The {@code migrate} profile is the supported way to run Flyway as a one-off job: it must migrate
 * as {@code evora_migrator} without ever opening an application (runtime) connection pool, so the
 * privileged P001 step can run before {@code evora_app_runtime} connects.
 */
class MigrateProfileIntegrationTest {

    private static EvoraTestDatabase database;

    @BeforeAll
    static void startFreshDatabase() {
        database = EvoraTestDatabase.start();
    }

    @Test
    void migrateProfileRunsFlywayOnlyAsMigratorAndIsRepeatable() {
        try (ConfigurableApplicationContext context = runMigrateProfile()) {
            assertThat(context.getBeanProvider(Flyway.class).getIfAvailable()).isNotNull();
            assertThat(context.getBeanProvider(DataSource.class).getIfAvailable())
                    .as("no application DataSource in migrate profile").isNull();
            assertThat(context.getBeanProvider(EntityManagerFactory.class).getIfAvailable())
                    .as("no JPA in migrate profile").isNull();
        }

        JdbcTemplate superuser = database.superuserJdbc();
        assertThat(superuser.queryForList(
                "SELECT version FROM evora.flyway_schema_history WHERE version IS NOT NULL AND success "
                        + "AND installed_by = ? ORDER BY installed_rank", String.class, MIGRATOR))
                .containsExactly("1", "2", "3", "4", "5");
        assertThat(superuser.queryForObject(
                "SELECT count(*) FROM pg_stat_activity WHERE usename = ?", Long.class, RUNTIME)).isZero();
        assertThat(superuser.queryForObject(
                "SELECT has_table_privilege(?, 'evora.flyway_schema_history', 'SELECT')", Boolean.class, RUNTIME))
                .isFalse();

        // Privileged step after V2, then a second run is a no-op.
        database.runSuperuserScript(EvoraTestDatabase.P001_LOCAL);
        long historyRows = superuser.queryForObject("SELECT count(*) FROM evora.flyway_schema_history", Long.class);
        try (ConfigurableApplicationContext ignored = runMigrateProfile()) {
            assertThat(superuser.queryForObject("SELECT count(*) FROM evora.flyway_schema_history", Long.class))
                    .isEqualTo(historyRows);
        }
        assertThat(superuser.queryForObject(
                "SELECT count(*) FROM pg_constraint WHERE conname = 'fk_user_profiles_auth_user'", Long.class))
                .isOne();
    }

    private static ConfigurableApplicationContext runMigrateProfile() {
        // Command-line arguments outrank any value a developer's .env could supply.
        return new SpringApplicationBuilder(EvoraBackendApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("migrate")
                .run("--spring.flyway.url=" + database.jdbcUrl(),
                        "--spring.flyway.user=" + MIGRATOR,
                        "--spring.flyway.password=" + database.migratorPassword());
    }
}
