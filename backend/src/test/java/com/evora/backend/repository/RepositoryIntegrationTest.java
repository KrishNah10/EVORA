package com.evora.backend.repository;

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

import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.Journey;
import com.evora.backend.entity.JourneyRoute;
import com.evora.backend.entity.UserProfile;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.enums.DistanceUnit;
import com.evora.backend.entity.enums.StationExternalSource;
import com.evora.backend.entity.enums.TelemetryCapability;
import com.evora.backend.entity.enums.VehicleCategory;
import com.evora.backend.support.AbstractPostgresIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Exercises every repository through JPA as {@code evora_app_runtime} (after Hibernate
 * {@code ddl-auto: validate} accepted all nine entity mappings) and checks owner scoping.
 */
class RepositoryIntegrationTest extends AbstractPostgresIntegrationTest {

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
    void userProfileDefaultsAndAuditColumnsRoundTrip() {
        UserProfile loaded = profiles.findById(owner).orElseThrow();
        assertThat(loaded.getPreferredDistanceUnit()).isEqualTo(DistanceUnit.KM);
        assertThat(loaded.getPreferredCurrency()).isEqualTo("INR");
        assertThat(loaded.getTimezone()).isEqualTo("Asia/Kolkata");
        assertThat(loaded.getSyncVersion()).isEqualTo(1L);
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.isNew()).isFalse();

        Instant createdAt = loaded.getCreatedAt();
        loaded.setPreferredDistanceUnit(DistanceUnit.MI);
        UserProfile updated = profiles.saveAndFlush(loaded);
        UserProfile reloaded = profiles.findById(owner).orElseThrow();
        assertThat(reloaded.getPreferredDistanceUnit()).isEqualTo(DistanceUnit.MI);
        assertThat(reloaded.getCreatedAt()).isEqualTo(createdAt);
        assertThat(reloaded.getUpdatedAt()).isAfterOrEqualTo(updated.getCreatedAt());
    }

    @Test
    void enumsArePersistedAsCheckConstrainedStrings() {
        Vehicle vehicle = vehicle(owner, sharedSpec.getId());
        vehicle.setTelemetryCapability(TelemetryCapability.OBD_BLE);
        vehicle.setTelemetryProvider("elm327");
        vehicles.save(vehicle);
        assertThat(runtimeJdbc.queryForObject(
                "SELECT telemetry_capability FROM evora.vehicles WHERE id = ?", String.class, vehicle.getId()))
                .isEqualTo("OBD_BLE");
    }

    @Test
    void vehicleReadsAreOwnerScopedAndExcludeTombstones() {
        Vehicle mine = vehicle(owner, sharedSpec.getId());
        mine.setDefaultVehicle(true);
        vehicles.save(mine);

        assertThat(vehicles.findByIdAndUserIdAndDeletedAtIsNull(mine.getId(), owner)).isPresent();
        assertThat(vehicles.findByIdAndUserIdAndDeletedAtIsNull(mine.getId(), otherUser)).isEmpty();
        assertThat(vehicles.findByUserIdAndDefaultVehicleTrueAndDeletedAtIsNull(owner)).contains(mine);
        assertThat(vehicles.findAllByUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(otherUser)).isEmpty();

        Vehicle loaded = vehicles.findByIdAndUserIdAndDeletedAtIsNull(mine.getId(), owner).orElseThrow();
        loaded.setDeletedAt(Instant.now());
        vehicles.saveAndFlush(loaded);
        assertThat(vehicles.findByIdAndUserIdAndDeletedAtIsNull(mine.getId(), owner)).isEmpty();
    }

    @Test
    void stationCatalogAndConnectorsAreQueryable() {
        ChargingStation station = station();
        station.setExternalSource(StationExternalSource.OPEN_CHARGE_MAP);
        station.setExternalStationId("ocm-" + UUID.randomUUID());
        stations.save(station);
        connectors.save(connector(station.getId(), "B"));
        connectors.save(connector(station.getId(), "A"));

        assertThat(stations.findByExternalSourceAndExternalStationId(
                StationExternalSource.OPEN_CHARGE_MAP, station.getExternalStationId())).contains(station);
        assertThat(stations.findAllByLatitudeBetweenAndLongitudeBetween(
                new BigDecimal("12.9"), new BigDecimal("13.0"), new BigDecimal("77.5"), new BigDecimal("77.6")))
                .contains(station);
        assertThat(connectors.findAllByStationIdOrderByConnectorCodeAsc(station.getId()))
                .extracting(ChargingConnector::getConnectorCode).containsExactly("A", "B");
        assertThat(specs.findAllByVehicleCategoryOrderByMakeAscModelAsc(VehicleCategory.FOUR_WHEELER))
                .contains(sharedSpec);
    }

    @Test
    void journeyAggregateIsPersistedAndRoutesAreOwnerScopedThroughTheirJourney() {
        Vehicle vehicle = vehicles.save(vehicle(owner, sharedSpec.getId()));
        Journey journey = journeys.save(journey(owner, vehicle.getId()));
        JourneyRoute first = route(journey.getId(), 1);
        first.setWaypointsSummaryJson("{\"stops\": [{\"name\": \"Mandya\", \"socPct\": 41.5}]}");
        routes.save(first);
        JourneyRoute second = route(journey.getId(), 2);
        second.setSelected(true);
        routes.save(second);

        assertThat(journeys.findByIdAndUserIdAndDeletedAtIsNull(journey.getId(), owner)).isPresent();
        assertThat(journeys.findByIdAndUserIdAndDeletedAtIsNull(journey.getId(), otherUser)).isEmpty();
        assertThat(routes.findAllOwnedByJourney(owner, journey.getId()))
                .extracting(JourneyRoute::getRouteVersion).containsExactly(1, 2);
        assertThat(routes.findAllOwnedByJourney(otherUser, journey.getId())).isEmpty();
        assertThat(routes.findSelectedOwnedByJourney(owner, journey.getId())).contains(second);

        // jsonb round trip (stored as jsonb, read back as JSON text)
        assertThat(runtimeJdbc.queryForObject(
                "SELECT waypoints_summary_json -> 'stops' -> 0 ->> 'name' FROM evora.journey_routes WHERE id = ?",
                String.class, first.getId())).isEqualTo("Mandya");
        assertThat(routes.findAllOwnedByJourney(owner, journey.getId()).getFirst().getWaypointsSummaryJson())
                .contains("Mandya");
    }

    @Test
    void chargingSessionsAndBatteryReadingsAreOwnerScoped() {
        Vehicle vehicle = vehicles.save(vehicle(owner, sharedSpec.getId()));
        Journey journey = journeys.save(journey(owner, vehicle.getId()));
        ChargingStation station = stations.save(station());
        ChargingConnector gun = connectors.save(connector(station.getId(), "G1"));

        ChargingSession session = session(owner, vehicle.getId());
        session.setJourneyId(journey.getId());
        session.setStationId(station.getId());
        session.setConnectorId(gun.getId());
        session.setEnergyDeliveredKwh(new BigDecimal("18.250"));
        sessions.save(session);

        assertThat(sessions.findByIdAndUserIdAndDeletedAtIsNull(session.getId(), owner)).isPresent();
        assertThat(sessions.findByIdAndUserIdAndDeletedAtIsNull(session.getId(), otherUser)).isEmpty();
        assertThat(sessions.findAllByUserIdAndJourneyIdAndDeletedAtIsNullOrderByStartedAtAsc(owner, journey.getId()))
                .containsExactly(session);

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        readings.save(reading(owner, vehicle.getId(), now.minus(2, ChronoUnit.HOURS), "80.00"));
        readings.save(reading(owner, vehicle.getId(), now.minus(1, ChronoUnit.HOURS), "64.50"));

        assertThat(readings.findFirstByUserIdAndVehicleIdOrderByRecordedAtDesc(owner, vehicle.getId()))
                .get().extracting(r -> r.getSocPct()).isEqualTo(new BigDecimal("64.50"));
        assertThat(readings.findFirstByUserIdAndVehicleIdOrderByRecordedAtDesc(otherUser, vehicle.getId())).isEmpty();
        assertThat(readings.findAllByUserIdAndVehicleIdAndRecordedAtBetweenOrderByRecordedAtAsc(
                owner, vehicle.getId(), now.minus(3, ChronoUnit.HOURS), now)).hasSize(2);
    }
}
