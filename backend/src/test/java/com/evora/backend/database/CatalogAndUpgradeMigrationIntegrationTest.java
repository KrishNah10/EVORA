package com.evora.backend.database;

import static com.evora.backend.support.EvoraTestDatabase.APP_USER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evora.backend.support.AbstractPostgresIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/**
 * Flyway V6 (catalogue provenance, account-deletion tombstones, VIN privacy) and V7 (Tata Motors / Mahindra
 * catalogue): the seeded data, the database rules that keep it honest, and an upgrade of a database that already
 * holds V5 data.
 */
class CatalogAndUpgradeMigrationIntegrationTest extends AbstractPostgresIntegrationTest {

    private static final String SEEDED = "make IN ('Tata Motors', 'Mahindra') AND is_verified_catalog";

    private final JdbcTemplate jdbc = DATABASE.jdbc();

    @Test
    void v7SeedsThirtyVerifiedTataAndMahindraSpecsWithSources() {
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_specs WHERE " + SEEDED)).isEqualTo(30);
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_specs WHERE make = 'Tata Motors' AND is_verified_catalog"))
                .isEqualTo(19);
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_spec_sources s JOIN evora.vehicle_battery_specs v "
                + "ON v.id = s.battery_spec_id WHERE v." + SEEDED.replace(" AND ", " AND v."))).isEqualTo(68);
    }

    @Test
    void everySeededSpecIsTraceableToAManufacturerSourceForItsCapacity() {
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_specs v WHERE " + SEEDED
                + " AND NOT EXISTS (SELECT 1 FROM evora.vehicle_battery_spec_sources s WHERE s.battery_spec_id = v.id "
                + "AND s.fields_covered LIKE '%nominal_capacity_kwh%')")).isZero();
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_specs v WHERE " + SEEDED
                + " AND rated_range_km IS NOT NULL AND NOT EXISTS (SELECT 1 FROM evora.vehicle_battery_spec_sources s "
                + "WHERE s.battery_spec_id = v.id AND s.fields_covered LIKE '%rated_range_km%')")).isZero();
        assertThat(jdbc.queryForList("SELECT DISTINCT verified_on::text FROM evora.vehicle_battery_spec_sources s "
                + "JOIN evora.vehicle_battery_specs v ON v.id = s.battery_spec_id WHERE v.make IN ('Tata Motors', 'Mahindra')",
                String.class)).containsExactly("2026-12-07");
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_spec_sources WHERE source_url NOT LIKE 'https://%' "
                + "OR btrim(source_title) = '' OR btrim(publisher) = ''")).isZero();
    }

    @Test
    void unpublishedValuesAreNullNeverEstimated() {
        // No manufacturer source publishes usable capacity, nominal voltage or a baseline efficiency.
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_specs WHERE " + SEEDED
                + " AND (usable_capacity_kwh IS NOT NULL OR nominal_voltage_v IS NOT NULL "
                + "OR baseline_efficiency_wh_per_km IS NOT NULL OR model_year IS NOT NULL)")).isZero();
        // Disputed ranges stay empty: BE 6 59 kWh (556 vs 535), XEV 9e 59 kWh (542 vs 522), XUV400 Pro 34.5 (375 vs 359).
        assertThat(jdbc.queryForList("SELECT model || ' ' || nominal_capacity_kwh::numeric(6,1) FROM evora.vehicle_battery_specs "
                + "WHERE " + SEEDED + " AND rated_range_km IS NULL ORDER BY 1", String.class))
                .containsExactly("BE 6 59.0", "Harrier.ev 65.0", "Sierra.ev 63.0", "Tiago.ev 19.2", "XEV 9e 59.0", "XUV400 34.5");
        assertThat(count("SELECT count(*) FROM evora.vehicle_battery_specs WHERE " + SEEDED
                + " AND battery_chemistry IS NOT NULL AND NOT (make = 'Mahindra' AND battery_chemistry = 'LFP')")).isZero();
    }

    @Test
    void historicalAndConflictingFiguresArePreservedAsEvidence() {
        assertThat(jdbc.queryForObject("SELECT string_agg(s.evidence_note, ' ') FROM evora.vehicle_battery_spec_sources s "
                + "JOIN evora.vehicle_battery_specs v ON v.id = s.battery_spec_id WHERE v.model = 'Nexon EV MAX'", String.class))
                .contains("437 km").contains("453 km");
        assertThat(jdbc.queryForObject("SELECT string_agg(s.evidence_note, ' ') FROM evora.vehicle_battery_spec_sources s "
                + "JOIN evora.vehicle_battery_specs v ON v.id = s.battery_spec_id WHERE v.model = 'BE 6' "
                + "AND v.nominal_capacity_kwh = 59", String.class)).contains("556").contains("535");
    }

    @Test
    void differentGenerationsWithTheSameCapacityAreDistinctRows() {
        assertThat(jdbc.queryForList("SELECT model || '|' || generation || '|' || rated_range_km::int FROM evora.vehicle_battery_specs "
                + "WHERE " + SEEDED + " AND nominal_capacity_kwh = 40.5 ORDER BY launched_on", String.class))
                .containsExactly("Nexon EV MAX|MAX (2022)|453", "Nexon.ev|All-new (2023)|465");
        assertThat(jdbc.queryForList("SELECT coalesce(drive_layout, '-') || ' ' || rated_range_km::int FROM evora.vehicle_battery_specs "
                + "WHERE model = 'Harrier.ev' AND nominal_capacity_kwh = 75 ORDER BY drive_layout", String.class))
                .containsExactly("AWD 622", "RWD 627");
    }

    @Test
    void verifiedDuplicatesAreRejectedCaseInsensitivelyButCustomCopiesAreAllowed() {
        String duplicate = "INSERT INTO evora.vehicle_battery_specs (id, make, model, generation, variant, vehicle_category, "
                + "nominal_capacity_kwh, is_verified_catalog) VALUES (?, ?, 'NEXON.EV', 'all-new (2023)', ?, 'FOUR_WHEELER', 30, ?)";
        assertThatThrownBy(() -> jdbc.update(duplicate, UUID.randomUUID(), "TATA MOTORS", "MR (renamed label)", true))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_vehicle_battery_specs_catalog");
        UUID custom = UUID.randomUUID();
        assertThat(jdbc.update(duplicate, custom, "Tata Motors", "Custom copy", false)).isEqualTo(1);
        jdbc.update("DELETE FROM evora.vehicle_battery_specs WHERE id = ?", custom);
    }

    @Test
    void verifiedRowsNeedATestCycleForTheirRangeAndValidDriveLayout() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO evora.vehicle_battery_specs (id, make, model, vehicle_category, "
                + "nominal_capacity_kwh, rated_range_km, is_verified_catalog) VALUES (?, 'X', 'Y', 'FOUR_WHEELER', 40, 400, true)",
                UUID.randomUUID())).hasMessageContaining("ck_vehicle_battery_specs_range_cycle");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO evora.vehicle_battery_specs (id, make, model, vehicle_category, "
                + "nominal_capacity_kwh, drive_layout) VALUES (?, 'X', 'Y', 'FOUR_WHEELER', 40, '4WD')", UUID.randomUUID()))
                .hasMessageContaining("ck_vehicle_battery_specs_drive_layout");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO evora.vehicle_battery_specs (id, make, model, vehicle_category, "
                + "nominal_capacity_kwh, usable_capacity_kwh) VALUES (?, 'X', 'Y', 'FOUR_WHEELER', 40, 41)", UUID.randomUUID()))
                .hasMessageContaining("ck_vehicle_battery_specs_usable_capacity");
    }

    @Test
    void sourcesRequireHttpsUrlTitlePublisherAndVerificationDate() {
        UUID spec = jdbc.queryForObject("SELECT id FROM evora.vehicle_battery_specs WHERE " + SEEDED + " LIMIT 1", UUID.class);
        String insert = "INSERT INTO evora.vehicle_battery_spec_sources (id, battery_spec_id, source_url, source_title, publisher, "
                + "verified_on, fields_covered) VALUES (?, ?, ?, ?, 'Tata Motors', ?::date, 'nominal_capacity_kwh')";
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), spec, "http://example.com/a", "T", "2026-12-07"))
                .hasMessageContaining("ck_vehicle_battery_spec_sources_url");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), spec, "https://example.com/a", " ", "2026-12-07"))
                .hasMessageContaining("ck_vehicle_battery_spec_sources_title");
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), spec, "https://example.com/a", "T", null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), UUID.randomUUID(), "https://example.com/a", "T", "2026-12-07"))
                .hasMessageContaining("fk_vehicle_battery_spec_sources_spec");
    }

    /**
     * A database that already ran V1-V5 and holds user data upgrades to V7 without losing or altering anything,
     * including a verified spec keyed by model year and two accounts sharing nothing.
     */
    @Test
    void anExistingV5DatabaseWithDataUpgradesToV7Intact() {
        String database = "evora_upgrade_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        jdbc.execute("CREATE DATABASE " + database);
        try {
            SingleConnectionDataSource dataSource = new SingleConnectionDataSource(
                    DATABASE.jdbcUrlFor(database), APP_USER, DATABASE.password(), true);
            try {
                Flyway v5 = flyway(dataSource).target("5").load();
                v5.migrate();
                JdbcTemplate old = new JdbcTemplate(dataSource);
                UUID user = UUID.randomUUID();
                UUID spec = UUID.randomUUID();
                UUID vehicle = UUID.randomUUID();
                UUID journey = UUID.randomUUID();
                old.update("INSERT INTO evora.user_profiles (id, display_name) VALUES (?, 'Existing driver')", user);
                old.update("INSERT INTO evora.vehicle_battery_specs (id, make, model, variant, model_year, vehicle_category, "
                        + "nominal_capacity_kwh, usable_capacity_kwh, baseline_efficiency_wh_per_km, primary_connector_type, "
                        + "is_verified_catalog) VALUES (?, 'Legacy', 'Custom EV', 'LR', 2023, 'FOUR_WHEELER', 40.5, 38, 140, 'CCS2', true)",
                        spec);
                old.update("INSERT INTO evora.vehicles (id, user_id, battery_spec_id, nickname, vin) VALUES (?, ?, ?, 'Daily', 'MA1LEGACYVIN00001')",
                        vehicle, user, spec);
                old.update("INSERT INTO evora.journeys (id, user_id, vehicle_id, origin_name, origin_latitude, origin_longitude, "
                        + "destination_name, destination_latitude, destination_longitude, initial_soc_pct, initial_soc_source, "
                        + "target_arrival_soc_pct) VALUES (?, ?, ?, 'A', 12.9, 77.5, 'B', 13.0, 77.6, 80, 'MANUAL', 20)",
                        journey, user, vehicle);
                old.update("INSERT INTO evora.charging_sessions (id, user_id, vehicle_id, journey_id, data_source) "
                        + "VALUES (?, ?, ?, ?, 'MANUAL')", UUID.randomUUID(), user, vehicle, journey);
                old.update("INSERT INTO evora.battery_consumption_records (id, user_id, vehicle_id, recorded_at, data_source, soc_pct) "
                        + "VALUES (?, ?, ?, now(), 'MANUAL', 64.5)", UUID.randomUUID(), user, vehicle);
                String before = snapshot(old);

                assertThat(flyway(dataSource).load().migrate().migrationsExecuted).isEqualTo(3);

                assertThat(snapshot(old)).isEqualTo(before);
                assertThat(old.queryForList("SELECT version FROM evora.flyway_schema_history WHERE version IS NOT NULL "
                        + "ORDER BY installed_rank", String.class)).containsExactly("1", "2", "3", "4", "5", "6", "7", "8");
                assertThat(old.queryForObject("SELECT last_change_seq FROM evora.user_sync_state WHERE user_id = ?",
                        Long.class, user)).isEqualTo(5L);
                assertThat(old.queryForObject("SELECT count(*) FROM evora.sync_change_log WHERE user_id = ?",
                        Long.class, user)).isEqualTo(5L);
                assertThat(old.queryForObject("SELECT count(*) FROM evora.vehicle_battery_specs WHERE "
                        + SEEDED, Long.class)).isEqualTo(30);
                assertThat(old.queryForObject("SELECT usable_capacity_kwh::text || '/' || model_year FROM evora.vehicle_battery_specs "
                        + "WHERE id = ?", String.class, spec)).isEqualTo("38.000/2023");
                // V6 per-owner VIN uniqueness: another account may now register the same VIN.
                UUID other = UUID.randomUUID();
                old.update("INSERT INTO evora.user_profiles (id, display_name) VALUES (?, 'Other')", other);
                old.update("INSERT INTO evora.vehicles (id, user_id, battery_spec_id, nickname, vin) VALUES (?, ?, ?, 'Shared', "
                        + "'MA1LEGACYVIN00001')", UUID.randomUUID(), other, spec);
                assertThat(flyway(dataSource).load().validateWithResult().validationSuccessful).isTrue();
            } finally {
                dataSource.destroy();
            }
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration flyway(SingleConnectionDataSource dataSource) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .schemas("evora")
                .defaultSchema("evora")
                .createSchemas(true);
    }

    /** Every user-owned and pre-existing catalogue row, rendered as text, to prove an upgrade changed nothing. */
    private static String snapshot(JdbcTemplate db) {
        List<Map<String, Object>> rows = db.queryForList("""
                SELECT 'profile' AS t, (row_to_json(p)::jsonb - 'change_seq')::text AS r FROM evora.user_profiles p
                UNION ALL SELECT 'vehicle', (row_to_json(v)::jsonb - 'updated_at' - 'change_seq' - 'create_payload_hash')::text FROM evora.vehicles v
                UNION ALL SELECT 'journey', (row_to_json(j)::jsonb - 'change_seq' - 'create_payload_hash')::text FROM evora.journeys j
                UNION ALL SELECT 'session', (row_to_json(s)::jsonb - 'change_seq' - 'create_payload_hash')::text FROM evora.charging_sessions s
                UNION ALL SELECT 'reading', (row_to_json(b)::jsonb - 'change_seq')::text FROM evora.battery_consumption_records b
                UNION ALL SELECT 'spec', (row_to_json(c)::jsonb - 'generation' - 'drive_layout' - 'range_test_cycle'
                    - 'launched_on' - 'variant_names')::text FROM evora.vehicle_battery_specs c WHERE c.make = 'Legacy'
                ORDER BY 1, 2
                """);
        return rows.toString();
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
