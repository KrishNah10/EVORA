package com.evora.backend.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Disposable PostgreSQL 17 database initialised exactly like a fresh local Docker volume:
 * the repository's {@code local/init} scripts run from {@code /docker-entrypoint-initdb.d}.
 * <p>
 * The container is independent of the developer's {@code evora-postgres-dev} container and volume.
 * Role passwords are random per run and exist only in memory.
 */
public final class EvoraTestDatabase {

    public static final String MIGRATOR = "evora_migrator";
    public static final String RUNTIME = "evora_app_runtime";

    private static final Path SECURITY_LOCAL = Path.of("docs", "database", "security", "local");
    public static final Path P001_LOCAL =
            SECURITY_LOCAL.resolve(Path.of("privileged", "p001-local-user-profiles-auth-fk.sql"));

    private final PostgreSQLContainer container;
    private final String migratorPassword = randomSecret();
    private final String runtimePassword = randomSecret();
    private JdbcTemplate superuserJdbc;

    private EvoraTestDatabase(PostgreSQLContainer container) {
        this.container = container;
    }

    /** Starts a new container, runs the local init scripts, and sets test-only role passwords. */
    public static EvoraTestDatabase start() {
        PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"))
                .withDatabaseName("evora_it")
                .withUsername("evora_bootstrap")
                .withPassword(randomSecret())
                .withCopyFileToContainer(initScript("01-local-auth-stub.sql"),
                        "/docker-entrypoint-initdb.d/01-local-auth-stub.sql")
                .withCopyFileToContainer(initScript("02-local-roles.sql"),
                        "/docker-entrypoint-initdb.d/02-local-roles.sql");
        container.start();
        EvoraTestDatabase database = new EvoraTestDatabase(container);
        database.superuserJdbc().execute("ALTER ROLE " + MIGRATOR + " PASSWORD '" + database.migratorPassword + "'");
        database.superuserJdbc().execute("ALTER ROLE " + RUNTIME + " PASSWORD '" + database.runtimePassword + "'");
        return database;
    }

    private static MountableFile initScript(String name) {
        Path script = SECURITY_LOCAL.resolve(Path.of("init", name));
        if (!Files.isRegularFile(script)) {
            throw new IllegalStateException("Missing local init script " + script.toAbsolutePath());
        }
        return MountableFile.forHostPath(script);
    }

    private static String randomSecret() {
        return "it-" + UUID.randomUUID();
    }

    public String jdbcUrl() {
        return container.getJdbcUrl();
    }

    public String migratorPassword() {
        return migratorPassword;
    }

    public String runtimePassword() {
        return runtimePassword;
    }

    /** Superuser access for fixtures (e.g. {@code auth.users} rows) and catalog assertions. */
    public synchronized JdbcTemplate superuserJdbc() {
        if (superuserJdbc == null) {
            superuserJdbc = new JdbcTemplate(new SingleConnectionDataSource(
                    container.getJdbcUrl(), container.getUsername(), container.getPassword(), true));
        }
        return superuserJdbc;
    }

    public JdbcTemplate jdbcAs(String role, String password) {
        return new JdbcTemplate(new SingleConnectionDataSource(container.getJdbcUrl(), role, password, true));
    }

    /**
     * Runs a repository SQL script as the bootstrap superuser, the way {@code psql -v ON_ERROR_STOP=1}
     * would (psql meta-commands such as {@code \set} are skipped).
     */
    public void runSuperuserScript(Path script) {
        String sql;
        try {
            sql = Files.readAllLines(script).stream()
                    .filter(line -> !line.stripLeading().startsWith("\\"))
                    .collect(Collectors.joining("\n"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        try (Connection connection = DriverManager.getConnection(
                container.getJdbcUrl(), container.getUsername(), container.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException("Script failed: " + script, e);
        }
    }
}
