package com.evora.backend.support;

import com.evora.backend.entity.BatteryConsumptionRecord;
import com.evora.backend.entity.ChargingConnector;
import com.evora.backend.entity.ChargingSession;
import com.evora.backend.entity.ChargingStation;
import com.evora.backend.entity.Journey;
import com.evora.backend.entity.JourneyRoute;
import com.evora.backend.entity.UserProfile;
import com.evora.backend.entity.Vehicle;
import com.evora.backend.entity.VehicleBatterySpec;
import com.evora.backend.entity.enums.ChargingDataSource;
import com.evora.backend.entity.enums.ConnectorType;
import com.evora.backend.entity.enums.PowerType;
import com.evora.backend.entity.enums.RouteSource;
import com.evora.backend.entity.enums.SocSource;
import com.evora.backend.entity.enums.VehicleCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Builders for valid, transient entities. Every call uses fresh UUIDs, so tests sharing one
 * database never collide and need no cleanup.
 */
public final class TestFixtures {

    private TestFixtures() {
    }

    /** Inserts a row into the local {@code auth.users} stub (as superuser) and returns its id. */
    public static UUID createAuthUser(JdbcTemplate superuser) {
        UUID id = UUID.randomUUID();
        superuser.update("INSERT INTO auth.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        return id;
    }

    public static UserProfile profile(UUID authUserId) {
        UserProfile profile = new UserProfile(authUserId);
        profile.setDisplayName("Driver " + authUserId.toString().substring(0, 8));
        return profile;
    }

    public static VehicleBatterySpec spec() {
        VehicleBatterySpec spec = new VehicleBatterySpec(UUID.randomUUID());
        spec.setMake("TestMake");
        spec.setModel("Model-" + UUID.randomUUID().toString().substring(0, 8));
        spec.setVehicleCategory(VehicleCategory.FOUR_WHEELER);
        spec.setNominalCapacityKwh(new BigDecimal("45.000"));
        spec.setUsableCapacityKwh(new BigDecimal("40.500"));
        spec.setBaselineEfficiencyWhPerKm(new BigDecimal("140.000"));
        spec.setPrimaryConnectorType(ConnectorType.CCS2);
        return spec;
    }

    public static Vehicle vehicle(UUID userId, UUID specId) {
        Vehicle vehicle = new Vehicle(UUID.randomUUID());
        vehicle.setUserId(userId);
        vehicle.setBatterySpecId(specId);
        vehicle.setNickname("My EV");
        return vehicle;
    }

    public static ChargingStation station() {
        ChargingStation station = new ChargingStation(UUID.randomUUID());
        station.setName("Highway Fast Charge");
        station.setLatitude(new BigDecimal("12.971599"));
        station.setLongitude(new BigDecimal("77.594566"));
        return station;
    }

    public static ChargingConnector connector(UUID stationId, String code) {
        ChargingConnector connector = new ChargingConnector(UUID.randomUUID());
        connector.setStationId(stationId);
        connector.setConnectorCode(code);
        connector.setConnectorType(ConnectorType.CCS2);
        connector.setPowerType(PowerType.DC);
        connector.setMaxPowerKw(new BigDecimal("60.00"));
        return connector;
    }

    public static Journey journey(UUID userId, UUID vehicleId) {
        Journey journey = new Journey(UUID.randomUUID());
        journey.setUserId(userId);
        journey.setVehicleId(vehicleId);
        journey.setOriginName("Bengaluru");
        journey.setOriginLatitude(new BigDecimal("12.971599"));
        journey.setOriginLongitude(new BigDecimal("77.594566"));
        journey.setDestinationName("Mysuru");
        journey.setDestinationLatitude(new BigDecimal("12.295810"));
        journey.setDestinationLongitude(new BigDecimal("76.639381"));
        journey.setInitialSocPct(new BigDecimal("90.00"));
        journey.setInitialSocSource(SocSource.MANUAL);
        journey.setTargetArrivalSocPct(new BigDecimal("20.00"));
        return journey;
    }

    public static JourneyRoute route(UUID journeyId, int version) {
        JourneyRoute route = new JourneyRoute(UUID.randomUUID());
        route.setJourneyId(journeyId);
        route.setRouteVersion(version);
        route.setRouteSource(RouteSource.ONLINE_PLANNER);
        route.setTotalDistanceKm(new BigDecimal("145.200"));
        route.setEstimatedDurationMinutes(180);
        route.setEstimatedEnergyKwh(new BigDecimal("21.300"));
        route.setEstimatedArrivalSocPct(new BigDecimal("38.00"));
        return route;
    }

    public static ChargingSession session(UUID userId, UUID vehicleId) {
        ChargingSession session = new ChargingSession(UUID.randomUUID());
        session.setUserId(userId);
        session.setVehicleId(vehicleId);
        session.setDataSource(ChargingDataSource.MANUAL);
        session.setStartedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        return session;
    }

    public static BatteryConsumptionRecord reading(UUID userId, UUID vehicleId, Instant recordedAt, String socPct) {
        BatteryConsumptionRecord reading = new BatteryConsumptionRecord(UUID.randomUUID());
        reading.setUserId(userId);
        reading.setVehicleId(vehicleId);
        reading.setRecordedAt(recordedAt.truncatedTo(ChronoUnit.MICROS));
        reading.setDataSource(SocSource.MANUAL);
        reading.setSocPct(new BigDecimal(socPct));
        return reading;
    }
}
