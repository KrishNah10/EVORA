package com.evora.backend.database;

import static com.evora.backend.support.EvoraTestDatabase.MIGRATOR;
import static com.evora.backend.support.EvoraTestDatabase.RUNTIME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.evora.backend.support.AbstractPostgresIntegrationTest;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Verifies Flyway V1-V5, the afterMigrate callback, the P001 auth FK and the least-privilege role
 * model on a real PostgreSQL 17 instance.
 */
class MigrationAndRoleSecurityIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final List<String> APPLICATION_TABLES = List.of(
            "user_profiles", "vehicle_battery_specs", "vehicles", "charging_stations", "charging_connectors",
            "journeys", "journey_routes", "charging_sessions", "battery_consumption_records");

    /** Application pool: connected as evora_app_runtime. */
    @Autowired
    private JdbcTemplate runtimeJdbc;

    private final JdbcTemplate superuser = DATABASE.superuserJdbc();

    @Test
    void applicationPoolConnectsAsRuntimeRole() {
        assertThat(runtimeJdbc.queryForObject("SELECT current_user", String.class)).isEqualTo(RUNTIME);
    }

    @Test
    void flywayAppliedV1ToV5InOrderAsMigrator() {
        List<Map<String, Object>> history = superuser.queryForList(
                "SELECT version, success, installed_by FROM evora.flyway_schema_history "
                        + "WHERE version IS NOT NULL ORDER BY installed_rank");
        assertThat(history).extracting(row -> row.get("version")).containsExactly("1", "2", "3", "4", "5");
        assertThat(history).allSatisfy(row -> {
            assertThat(row.get("success")).isEqualTo(true);
            assertThat(row.get("installed_by")).isEqualTo(MIGRATOR);
        });
    }

    @Test
    void schemaAndAllTablesAreOwnedByMigrator() {
        assertThat(superuser.queryForObject(
                "SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'evora'", String.class))
                .isEqualTo(MIGRATOR);
        List<String> owners = superuser.queryForList(
                "SELECT DISTINCT tableowner FROM pg_tables WHERE schemaname = 'evora'", String.class);
        assertThat(owners).containsExactly(MIGRATOR);
        List<String> tables = superuser.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'evora' AND tablename <> 'flyway_schema_history'",
                String.class);
        assertThat(tables).containsExactlyInAnyOrderElementsOf(APPLICATION_TABLES);
    }

    @Test
    void authForeignKeyIsAttachedByPrivilegedStepWithCascade() {
        Map<String, Object> fk = superuser.queryForMap("""
                SELECT confrelid::regclass::text AS target, confdeltype::text AS on_delete, convalidated
                FROM pg_constraint
                WHERE conname = 'fk_user_profiles_auth_user' AND conrelid = 'evora.user_profiles'::regclass
                """);
        assertThat(fk.get("target")).isEqualTo("auth.users");
        assertThat(fk.get("on_delete")).isEqualTo("c");
        assertThat(fk.get("convalidated")).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"user_profiles", "vehicle_battery_specs", "vehicles", "charging_stations",
            "charging_connectors", "journeys", "journey_routes", "charging_sessions", "battery_consumption_records"})
    void runtimeHasExactlyDmlOnApplicationTables(String table) {
        String qualified = "evora." + table;
        for (String granted : List.of("SELECT", "INSERT", "UPDATE", "DELETE")) {
            assertThat(hasTablePrivilege(RUNTIME, qualified, granted)).as("%s on %s", granted, table).isTrue();
        }
        for (String denied : List.of("TRUNCATE", "REFERENCES", "TRIGGER")) {
            assertThat(hasTablePrivilege(RUNTIME, qualified, denied)).as("%s on %s", denied, table).isFalse();
        }
    }

    @Test
    void afterMigrateCallbackLeavesRuntimeWithoutAccessToFlywayHistory() {
        for (String privilege : List.of("SELECT", "INSERT", "UPDATE", "DELETE", "TRUNCATE")) {
            assertThat(hasTablePrivilege(RUNTIME, "evora.flyway_schema_history", privilege))
                    .as(privilege).isFalse();
        }
        assertInsufficientPrivilege(() -> runtimeJdbc.queryForList("SELECT * FROM evora.flyway_schema_history"));
    }

    @Test
    void runtimeCannotCreateOrAlterSchemaObjects() {
        assertThat(superuser.queryForObject(
                "SELECT has_schema_privilege(?, 'evora', 'CREATE')", Boolean.class, RUNTIME)).isFalse();
        assertThat(superuser.queryForObject(
                "SELECT has_database_privilege(?, current_database(), 'CREATE')", Boolean.class, RUNTIME)).isFalse();
        assertInsufficientPrivilege(() -> runtimeJdbc.execute("CREATE TABLE evora.runtime_should_not_create (id int)"));
        assertInsufficientPrivilege(() -> runtimeJdbc.execute("ALTER TABLE evora.vehicles ADD COLUMN hacked int"));
        assertInsufficientPrivilege(() -> runtimeJdbc.execute("TRUNCATE evora.vehicles"));
        assertInsufficientPrivilege(() -> runtimeJdbc.execute("DROP TABLE evora.vehicles"));
    }

    @Test
    void runtimeHasNoAccessToAuthSchema() {
        assertThat(superuser.queryForObject(
                "SELECT has_schema_privilege(?, 'auth', 'USAGE')", Boolean.class, RUNTIME)).isFalse();
        assertInsufficientPrivilege(() -> runtimeJdbc.queryForList("SELECT id FROM auth.users"));
    }

    @Test
    void publicHasNoAccessToEvoraSchema() {
        assertThat(superuser.queryForObject(
                "SELECT has_schema_privilege('public', 'evora', 'USAGE')", Boolean.class)).isFalse();
        assertThat(superuser.queryForObject(
                "SELECT has_schema_privilege('public', 'evora', 'CREATE')", Boolean.class)).isFalse();
    }

    @Test
    void evoraRolesHaveNoElevatedAttributesOrMemberships() {
        List<Map<String, Object>> roles = superuser.queryForList("""
                SELECT rolname, rolsuper, rolcreaterole, rolcreatedb, rolreplication, rolbypassrls, rolinherit
                FROM pg_roles WHERE rolname IN (?, ?)
                """, MIGRATOR, RUNTIME);
        assertThat(roles).hasSize(2).allSatisfy(role -> {
            assertThat(role.get("rolsuper")).isEqualTo(false);
            assertThat(role.get("rolcreaterole")).isEqualTo(false);
            assertThat(role.get("rolcreatedb")).isEqualTo(false);
            assertThat(role.get("rolreplication")).isEqualTo(false);
            assertThat(role.get("rolbypassrls")).isEqualTo(false);
            assertThat(role.get("rolinherit")).isEqualTo(false);
        });
        assertThat(superuser.queryForObject("""
                SELECT count(*) FROM pg_auth_members am
                WHERE am.member IN (?::regrole, ?::regrole) OR am.roleid IN (?::regrole, ?::regrole)
                """, Long.class, MIGRATOR, RUNTIME, MIGRATOR, RUNTIME)).isZero();
    }

    @Test
    void rowLevelSecurityIsNotEnabledOnPrivateSchemaTables() {
        // Documented decision (DATABASE_DESIGN.md 2.3): ownership is enforced in the service layer and by
        // composite FKs; RLS stays off until a transaction-local user-context interceptor exists.
        assertThat(superuser.queryForObject(
                "SELECT count(*) FROM pg_class WHERE relnamespace = 'evora'::regnamespace AND relrowsecurity",
                Long.class)).isZero();
    }

    @Test
    void invariantTriggerFunctionsAreNotExecutableByRuntimeOrPublic() {
        List<String> functions = superuser.queryForList(
                "SELECT p.oid::regprocedure::text FROM pg_proc p WHERE p.pronamespace = 'evora'::regnamespace",
                String.class);
        assertThat(functions).containsExactlyInAnyOrder(
                "evora.ck_charging_sessions_connector_requires_station()",
                "evora.ck_battery_consumption_route_requires_journey()");
        for (String function : functions) {
            assertThat(superuser.queryForObject("SELECT has_function_privilege(?, ?, 'EXECUTE')",
                    Boolean.class, RUNTIME, function)).as(function).isFalse();
            assertThat(superuser.queryForObject("SELECT has_function_privilege('public', ?, 'EXECUTE')",
                    Boolean.class, function)).as(function).isFalse();
        }
    }

    /** PostgreSQL SQLSTATE 42501 = insufficient_privilege ("permission denied" / "must be owner"). */
    private static void assertInsufficientPrivilege(ThrowingCallable statement) {
        Throwable thrown = catchThrowable(statement);
        assertThat(thrown).isNotNull();
        Throwable cause = thrown;
        while (cause != null && !(cause instanceof SQLException)) {
            cause = cause.getCause();
        }
        assertThat(cause).as("SQLException cause of %s", thrown).isInstanceOf(SQLException.class);
        assertThat(((SQLException) cause).getSQLState()).as(cause.getMessage()).isEqualTo("42501");
    }

    private boolean hasTablePrivilege(String role, String table, String privilege) {
        return Boolean.TRUE.equals(superuser.queryForObject(
                "SELECT has_table_privilege(?, ?, ?)", Boolean.class, role, table, privilege));
    }
}
