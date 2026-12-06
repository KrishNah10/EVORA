package com.evora.backend.database;

import static com.evora.backend.support.TestFixtures.connector;
import static com.evora.backend.support.TestFixtures.createAuthUser;
import static com.evora.backend.support.TestFixtures.journey;
import static com.evora.backend.support.TestFixtures.profile;
import static com.evora.backend.support.TestFixtures.reading;
import static com.evora.backend.support.TestFixtures.route;
import static com.evora.backend.support.TestFixtures.session;
import static com.evora.backend.support.TestFixtures.spec;
import static com.evora.backend.support.TestFixtures.station;
import static com.evora.backend.support.TestFixtures.vehicle;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evora.backend.entity.BatteryConsumptionRecord;
import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.Journey;
import com.evora.backend.entity.JourneyRoute;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.repository.BatteryConsumptionRecordRepository;
import com.evora.backend.repository.ChargingConnectorRepository;
import com.evora.backend.repository.ChargingSessionRepository;
import com.evora.backend.repository.ChargingStationRepository;
import com.evora.backend.repository.JourneyRepository;
import com.evora.backend.repository.JourneyRouteRepository;
import com.evora.backend.repository.UserProfileRepository;
import com.evora.backend.repository.VehicleBatterySpecRepository;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.support.AbstractPostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Database-level guarantees from DATABASE_DESIGN.md sections 5-7: cross-tenant composite FKs,
 * column-list {@code ON DELETE SET NULL}, cascades from {@code auth.users}, CHECK and partial unique
 * constraints. Deletes run as {@code evora_app_runtime} unless they target {@code auth.users}.
 */
class ReferentialIntegrityIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired private UserProfileRepository profiles;
    @Autowired private VehicleBatterySpecRepository specs;
    @Autowired private VehicleRepository vehicles;
    @Autowired private ChargingStationRepository stations;
    @Autowired private ChargingConnectorRepository connectors;
    @Autowired private JourneyRepository journeys;
    @Autowired private JourneyRouteRepository routes;
    @Autowired private ChargingSessionRepository sessions;
    @Autowired private BatteryConsumptionRecordRepository readings;
    @Autowired private JdbcTemplate runtimeJdbc;

    private final JdbcTemplate superuser = DATABASE.superuserJdbc();

    private UUID owner;
    private UUID otherUser;
    private VehicleBatterySpec sharedSpec;

    @BeforeEach
    void createUsers() {
        owner = createAuthUser(superuser);
        otherUser = createAuthUser(superuser);
        profiles.save(profile(owner));
        profiles.save(profile(otherUser));
        sharedSpec = specs.save(spec());
    }

    @Test
    void profileRequiresExistingAuthUser() {
        assertThatThrownBy(() -> profiles.saveAndFlush(profile(UUID.randomUUID())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_user_profiles_auth_user");
    }

    @Test
    void journeyCannotReferenceAnotherUsersVehicle() {
        Vehicle foreignVehicle = vehicles.save(vehicle(otherUser, sharedSpec.getId()));
        assertThatThrownBy(() -> journeys.saveAndFlush(journey(owner, foreignVehicle.getId())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_journeys_user_vehicle");
    }

    @Test
    void chargingSessionCannotReferenceAnotherUsersJourney() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        Vehicle theirs = vehicles.save(vehicle(otherUser, sharedSpec.getId()));
        Journey theirJourney = journeys.save(journey(otherUser, theirs.getId()));
        ChargingSession session = session(owner, mine.getId());
        session.setJourneyId(theirJourney.getId());
        assertThatThrownBy(() -> sessions.saveAndFlush(session))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_charging_sessions_user_journey");
    }

    @Test
    void connectorMustBelongToTheReferencedStation() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        ChargingStation stationA = stations.save(station());
        ChargingStation stationB = stations.save(station());
        ChargingConnector gunOfB = connectors.save(connector(stationB.getId(), "B1"));
        ChargingSession session = session(owner, mine.getId());
        session.setStationId(stationA.getId());
        session.setConnectorId(gunOfB.getId());
        assertThatThrownBy(() -> sessions.saveAndFlush(session))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_charging_sessions_station_connector");
    }

    @Test
    void connectorWithoutStationIsRejectedAtCommit() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        ChargingStation station = stations.save(station());
        ChargingConnector gun = connectors.save(connector(station.getId(), "C1"));
        ChargingSession session = session(owner, mine.getId());
        session.setConnectorId(gun.getId());
        assertThatThrownBy(() -> sessions.saveAndFlush(session))
                .hasStackTraceContaining("ck_charging_sessions_connector_requires_station");
        assertThat(count("charging_sessions", session.getId())).isZero();
    }

    @Test
    void readingCannotPointAtAnotherUsersRouteWithoutAJourney() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        Vehicle theirs = vehicles.save(vehicle(otherUser, sharedSpec.getId()));
        Journey theirJourney = journeys.save(journey(otherUser, theirs.getId()));
        JourneyRoute theirRoute = routes.save(route(theirJourney.getId(), 1));
        BatteryConsumptionRecord reading = reading(owner, mine.getId(), Instant.now(), "50.00");
        reading.setJourneyRouteId(theirRoute.getId());
        assertThatThrownBy(() -> readings.saveAndFlush(reading))
                .hasStackTraceContaining("ck_battery_consumption_route_requires_journey");
        assertThat(count("battery_consumption_records", reading.getId())).isZero();
    }

    @Test
    void onlyOneActiveDefaultVehiclePerUser() {
        Vehicle first = vehicle(owner, sharedSpec.getId());
        first.setDefaultVehicle(true);
        vehicles.saveAndFlush(first);
        Vehicle second = vehicle(owner, sharedSpec.getId());
        second.setDefaultVehicle(true);
        assertThatThrownBy(() -> vehicles.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_vehicles_user_default");

        // A soft-deleted default no longer blocks a new default
        Vehicle tombstone = vehicles.findByIdAndUserIdAndDeletedAtIsNull(first.getId(), owner).orElseThrow();
        tombstone.setDeletedAt(Instant.now());
        vehicles.saveAndFlush(tombstone);
        Vehicle replacement = vehicle(owner, sharedSpec.getId());
        replacement.setDefaultVehicle(true);
        vehicles.saveAndFlush(replacement);
        assertThat(vehicles.findByUserIdAndDefaultVehicleTrueAndDeletedAtIsNull(owner)).contains(replacement);
    }

    @Test
    void checkConstraintsRejectOutOfRangeValues() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        assertThatThrownBy(() -> readings.saveAndFlush(reading(owner, mine.getId(), Instant.now(), "100.01")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_battery_consumption_soc");

        VehicleBatterySpec impossible = spec();
        impossible.setUsableCapacityKwh(new BigDecimal("99.000"));
        assertThatThrownBy(() -> specs.saveAndFlush(impossible))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_vehicle_battery_specs_usable_capacity");

        Vehicle noTelemetryWithProvider = vehicle(owner, sharedSpec.getId());
        noTelemetryWithProvider.setTelemetryProvider("oem-x");
        assertThatThrownBy(() -> vehicles.saveAndFlush(noTelemetryWithProvider))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_vehicles_telemetry_provider");
    }

    @Test
    void referencedBatterySpecCannotBeDeleted() {
        vehicles.save(vehicle(owner, sharedSpec.getId()));
        assertThatThrownBy(() -> runtimeJdbc.update(
                "DELETE FROM evora.vehicle_battery_specs WHERE id = ?", sharedSpec.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_vehicles_battery_spec");
    }

    @Test
    void deletingJourneyNullsOnlyJourneyLinksAndKeepsOwnership() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        Journey journey = journeys.save(journey(owner, mine.getId()));
        JourneyRoute route = routes.save(route(journey.getId(), 1));
        ChargingSession session = session(owner, mine.getId());
        session.setJourneyId(journey.getId());
        sessions.save(session);
        BatteryConsumptionRecord reading = reading(owner, mine.getId(), Instant.now(), "55.00");
        reading.setJourneyId(journey.getId());
        reading.setJourneyRouteId(route.getId());
        readings.save(reading);

        runtimeJdbc.update("DELETE FROM evora.journeys WHERE id = ?", journey.getId());

        assertThat(count("journey_routes", route.getId())).isZero();
        Map<String, Object> sessionRow = runtimeJdbc.queryForMap(
                "SELECT user_id, journey_id FROM evora.charging_sessions WHERE id = ?", session.getId());
        assertThat(sessionRow.get("journey_id")).isNull();
        assertThat(sessionRow.get("user_id")).isEqualTo(owner);
        Map<String, Object> readingRow = runtimeJdbc.queryForMap(
                "SELECT user_id, journey_id, journey_route_id FROM evora.battery_consumption_records WHERE id = ?",
                reading.getId());
        assertThat(readingRow.get("journey_id")).isNull();
        assertThat(readingRow.get("journey_route_id")).isNull();
        assertThat(readingRow.get("user_id")).isEqualTo(owner);
    }

    @Test
    void deletingRouteNullsOnlyTheRouteLinkOfReadings() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        Journey journey = journeys.save(journey(owner, mine.getId()));
        JourneyRoute route = routes.save(route(journey.getId(), 1));
        BatteryConsumptionRecord reading = reading(owner, mine.getId(), Instant.now(), "70.00");
        reading.setJourneyId(journey.getId());
        reading.setJourneyRouteId(route.getId());
        readings.save(reading);

        runtimeJdbc.update("DELETE FROM evora.journey_routes WHERE id = ?", route.getId());

        Map<String, Object> row = runtimeJdbc.queryForMap(
                "SELECT journey_id, journey_route_id FROM evora.battery_consumption_records WHERE id = ?",
                reading.getId());
        assertThat(row.get("journey_route_id")).isNull();
        assertThat(row.get("journey_id")).isEqualTo(journey.getId());
    }

    @Test
    void deletingConnectorOrStationKeepsSessionHistory() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        ChargingStation stationA = stations.save(station());
        ChargingConnector gunA = connectors.save(connector(stationA.getId(), "A1"));
        ChargingSession atConnector = session(owner, mine.getId());
        atConnector.setStationId(stationA.getId());
        atConnector.setConnectorId(gunA.getId());
        sessions.save(atConnector);

        runtimeJdbc.update("DELETE FROM evora.charging_connectors WHERE id = ?", gunA.getId());
        Map<String, Object> afterConnector = runtimeJdbc.queryForMap(
                "SELECT station_id, connector_id FROM evora.charging_sessions WHERE id = ?", atConnector.getId());
        assertThat(afterConnector.get("connector_id")).isNull();
        assertThat(afterConnector.get("station_id")).isEqualTo(stationA.getId());

        // Station delete cascades to its connectors and must null BOTH session columns without
        // tripping ck_charging_sessions_connector_requires_station.
        ChargingStation stationB = stations.save(station());
        ChargingConnector gunB = connectors.save(connector(stationB.getId(), "B1"));
        ChargingSession atStation = session(owner, mine.getId());
        atStation.setStationId(stationB.getId());
        atStation.setConnectorId(gunB.getId());
        sessions.save(atStation);

        runtimeJdbc.update("DELETE FROM evora.charging_stations WHERE id = ?", stationB.getId());
        Map<String, Object> afterStation = runtimeJdbc.queryForMap(
                "SELECT station_id, connector_id FROM evora.charging_sessions WHERE id = ?", atStation.getId());
        assertThat(afterStation.get("station_id")).isNull();
        assertThat(afterStation.get("connector_id")).isNull();
    }

    @Test
    void deletingAuthUserCascadesThroughAllUserOwnedData() {
        Vehicle mine = vehicles.save(vehicle(owner, sharedSpec.getId()));
        Journey journey = journeys.save(journey(owner, mine.getId()));
        JourneyRoute route = routes.save(route(journey.getId(), 1));
        ChargingStation station = stations.save(station());
        ChargingSession session = session(owner, mine.getId());
        session.setJourneyId(journey.getId());
        session.setStationId(station.getId());
        sessions.save(session);
        BatteryConsumptionRecord reading = reading(owner, mine.getId(), Instant.now(), "42.00");
        reading.setJourneyId(journey.getId());
        reading.setJourneyRouteId(route.getId());
        readings.save(reading);
        Vehicle untouched = vehicles.save(vehicle(otherUser, sharedSpec.getId()));

        // Supabase Auth deletes the user; RI actions run as the evora table owner.
        superuser.update("DELETE FROM auth.users WHERE id = ?", owner);

        assertThat(profiles.existsById(owner)).isFalse();
        assertThat(count("vehicles", mine.getId())).isZero();
        assertThat(count("journeys", journey.getId())).isZero();
        assertThat(count("journey_routes", route.getId())).isZero();
        assertThat(count("charging_sessions", session.getId())).isZero();
        assertThat(count("battery_consumption_records", reading.getId())).isZero();
        // Shared catalogs and other users are unaffected
        assertThat(count("charging_stations", station.getId())).isOne();
        assertThat(count("vehicle_battery_specs", sharedSpec.getId())).isOne();
        assertThat(count("vehicles", untouched.getId())).isOne();
    }

    private long count(String table, UUID id) {
        return runtimeJdbc.queryForObject("SELECT count(*) FROM evora." + table + " WHERE id = ?", Long.class, id);
    }
}
