package com.evora.backend.database;

import static com.evora.backend.support.EvoraTestDatabase.APP_USER;
import static org.assertj.core.api.Assertions.assertThat;

import com.evora.backend.support.AbstractPostgresIntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Verifies that Flyway V1-V8 build the expected {@code evora} schema on a fresh PostgreSQL 17 database
 * (Hibernate {@code ddl-auto: validate} has already passed when the context starts).
 */
class MigrationIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final List<String> APPLICATION_TABLES = List.of(
            "user_profiles", "vehicle_battery_specs", "vehicles", "charging_stations", "charging_connectors",
            "journeys", "journey_routes", "charging_sessions", "battery_consumption_records",
            "vehicle_battery_spec_sources", "deleted_accounts", "user_sync_state", "sync_change_log");

    @Autowired
    private JdbcTemplate appJdbc;

    private final JdbcTemplate catalog = DATABASE.jdbc();

    @Test
    void applicationPoolConnectsAsEvoraApp() {
        assertThat(appJdbc.queryForObject("SELECT current_user", String.class)).isEqualTo(APP_USER);
    }

    @Test
    void flywayAppliedV1ToV8InOrder() {
        List<Map<String, Object>> history = catalog.queryForList(
                "SELECT version, success, installed_by FROM evora.flyway_schema_history "
                        + "WHERE version IS NOT NULL ORDER BY installed_rank");
        assertThat(history).extracting(row -> row.get("version"))
                .containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
        assertThat(history).allSatisfy(row -> {
            assertThat(row.get("success")).isEqualTo(true);
            assertThat(row.get("installed_by")).isEqualTo(APP_USER);
        });
    }

    @Test
    void schemaContainsExactlyTheApplicationTables() {
        assertThat(catalog.queryForObject(
                "SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'evora'", String.class))
                .isEqualTo(APP_USER);
        List<String> tables = catalog.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = 'evora' AND tablename <> 'flyway_schema_history'",
                String.class);
        assertThat(tables).containsExactlyInAnyOrderElementsOf(APPLICATION_TABLES);
    }

    @Test
    void userProfilesIsTheRootTableWithNoExternalAuthDependency() {
        assertThat(catalog.queryForObject("""
                SELECT count(*) FROM pg_constraint
                WHERE contype = 'f' AND conrelid = 'evora.user_profiles'::regclass
                """, Long.class)).isZero();
        assertThat(catalog.queryForObject(
                "SELECT count(*) FROM pg_namespace WHERE nspname = 'auth'", Long.class)).isZero();
    }

    @Test
    void publicHasNoAccessToEvoraSchema() {
        assertThat(catalog.queryForObject(
                "SELECT has_schema_privilege('public', 'evora', 'USAGE')", Boolean.class)).isFalse();
        assertThat(catalog.queryForObject(
                "SELECT has_schema_privilege('public', 'evora', 'CREATE')", Boolean.class)).isFalse();
    }

    @Test
    void rowLevelSecurityIsNotEnabledOnPrivateSchemaTables() {
        // Documented decision (DATABASE_DESIGN.md 2.3): ownership is enforced in the service layer and by
        // composite FKs; RLS stays off until a transaction-local user-context interceptor exists.
        assertThat(catalog.queryForObject(
                "SELECT count(*) FROM pg_class WHERE relnamespace = 'evora'::regnamespace AND relrowsecurity",
                Long.class)).isZero();
    }

    @Test
    void invariantTriggerFunctionsExist() {
        assertThat(catalog.queryForList(
                "SELECT p.oid::regprocedure::text FROM pg_proc p WHERE p.pronamespace = 'evora'::regnamespace",
                String.class)).containsExactlyInAnyOrder(
                "evora.ck_charging_sessions_connector_requires_station()",
                "evora.ck_battery_consumption_route_requires_journey()",
                "evora.sync_is_deleting_account(uuid)",
                "evora.next_user_change_seq(uuid)",
                "evora.sync_user_profiles_before_write()",
                "evora.sync_user_profiles_after_write()",
                "evora.sync_user_profiles_before_delete()",
                "evora.sync_owned_before_write()",
                "evora.sync_soft_deletable_after_write()",
                "evora.sync_charging_sessions_after_write()",
                "evora.sync_battery_records_after_write()",
                "evora.sync_owned_after_delete()",
                "evora.sync_journeys_before_delete()",
                "evora.sync_journey_routes_before_write()",
                "evora.sync_journey_routes_after_write()",
                "evora.sync_journey_routes_after_delete()");
    }
}
