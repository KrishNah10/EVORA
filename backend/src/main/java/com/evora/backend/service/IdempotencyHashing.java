package com.evora.backend.service;

import static com.evora.backend.service.RequestValues.blankToNull;
import static com.evora.backend.service.RequestValues.coordinate;

import com.evora.backend.dto.journey.CreateJourneyRequest;
import com.evora.backend.dto.journey.CreateJourneyRouteRequest;
import com.evora.backend.dto.session.CreateChargingSessionRequest;
import com.evora.backend.dto.vehicle.CreateVehicleRequest;
import com.evora.backend.entity.enums.ChargingSessionStatus;
import com.evora.backend.entity.enums.ConfidenceLevel;
import com.evora.backend.entity.enums.SocSource;
import com.evora.backend.entity.enums.TelemetryCapability;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Produces deterministic lowercase SHA-256 hex digests of normalized create payloads (excluding server-assigned
 * metadata) so retries with client-generated UUIDs are verified without a separate idempotency table.
 */
final class IdempotencyHashing {

    private static final BigDecimal DEFAULT_RESERVE_SOC = new BigDecimal("15.00");
    private static final BigDecimal DEFAULT_TARGET_CHARGE_SOC = new BigDecimal("80.00");
    private static final ObjectMapper CANONICAL_MAPPER = new ObjectMapper();

    private IdempotencyHashing() {
    }

    static String forVehicle(UUID id, CreateVehicleRequest request) {
        TreeMap<String, Object> fields = new TreeMap<>();
        fields.put("id", uuid(id));
        fields.put("batterySpecId", uuid(request.batterySpecId()));
        fields.put("nickname", request.nickname() == null ? null : request.nickname().strip());
        fields.put("registrationNumber", upperBlankToNull(request.registrationNumber()));
        fields.put("vin", upperBlankToNull(request.vin()));
        fields.put("telemetryCapability",
                (request.telemetryCapability() != null ? request.telemetryCapability() : TelemetryCapability.NONE).name());
        fields.put("telemetryProvider", blankToNull(request.telemetryProvider()));
        fields.put("minReserveSocPct", scale(
                request.minReserveSocPct() != null ? request.minReserveSocPct() : DEFAULT_RESERVE_SOC, 2));
        fields.put("targetChargeSocPct", scale(
                request.targetChargeSocPct() != null ? request.targetChargeSocPct() : DEFAULT_TARGET_CHARGE_SOC, 2));
        fields.put("defaultVehicle", request.defaultVehicle());
        fields.put("clientUpdatedAt", instant(request.clientUpdatedAt()));
        return sha256(fields);
    }

    static String forJourney(UUID id, CreateJourneyRequest request) {
        TreeMap<String, Object> fields = new TreeMap<>();
        fields.put("id", uuid(id));
        fields.put("vehicleId", uuid(request.vehicleId()));
        fields.put("title", blankToNull(request.title()));
        fields.put("originName", request.originName() == null ? null : request.originName().strip());
        fields.put("originLatitude", scale(coordinate(request.originLatitude()), 6));
        fields.put("originLongitude", scale(coordinate(request.originLongitude()), 6));
        fields.put("destinationName", request.destinationName() == null ? null : request.destinationName().strip());
        fields.put("destinationLatitude", scale(coordinate(request.destinationLatitude()), 6));
        fields.put("destinationLongitude", scale(coordinate(request.destinationLongitude()), 6));
        fields.put("initialSocPct", scale(request.initialSocPct(), 2));
        fields.put("initialSocSource",
                (request.initialSocSource() != null ? request.initialSocSource() : SocSource.MANUAL).name());
        fields.put("targetArrivalSocPct", scale(request.targetArrivalSocPct(), 2));
        fields.put("plannedDepartureAt", instant(request.plannedDepartureAt()));
        fields.put("offlineCreated", Boolean.TRUE.equals(request.offlineCreated()));
        fields.put("clientUpdatedAt", instant(request.clientUpdatedAt()));
        return sha256(fields);
    }

    static String forChargingSession(UUID id, CreateChargingSessionRequest request) {
        TreeMap<String, Object> fields = new TreeMap<>();
        fields.put("id", uuid(id));
        fields.put("vehicleId", uuid(request.vehicleId()));
        fields.put("journeyId", uuid(request.journeyId()));
        fields.put("stationId", uuid(request.stationId()));
        fields.put("connectorId", uuid(request.connectorId()));
        fields.put("adHocLocationName", blankToNull(request.adHocLocationName()));
        fields.put("sessionStatus",
                (request.sessionStatus() != null ? request.sessionStatus() : ChargingSessionStatus.PLANNED).name());
        fields.put("dataSource", request.dataSource() == null ? null : request.dataSource().name());
        fields.put("startedAt", instant(request.startedAt()));
        fields.put("endedAt", instant(request.endedAt()));
        fields.put("startSocPct", scale(request.startSocPct(), 2));
        fields.put("endSocPct", scale(reqOrNull(request.endSocPct()), 2));
        fields.put("energyDeliveredKwh", scale(request.energyDeliveredKwh(), 3));
        fields.put("peakPowerKw", scale(request.peakPowerKw(), 2));
        fields.put("totalCostInr", scale(request.totalCostInr(), 2));
        fields.put("clientUpdatedAt", instant(request.clientUpdatedAt()));
        return sha256(fields);
    }

    static String forJourneyRoute(UUID id, UUID journeyId, CreateJourneyRouteRequest request) {
        TreeMap<String, Object> fields = new TreeMap<>();
        fields.put("id", uuid(id));
        fields.put("journeyId", uuid(journeyId));
        fields.put("routeSource", request.routeSource() == null ? null : request.routeSource().name());
        fields.put("totalDistanceKm", scale(request.totalDistanceKm(), 3));
        fields.put("estimatedDurationMinutes", request.estimatedDurationMinutes());
        fields.put("estimatedEnergyKwh", scale(request.estimatedEnergyKwh(), 3));
        fields.put("estimatedArrivalSocPct", scale(request.estimatedArrivalSocPct(), 2));
        fields.put("predictedChargingStops",
                request.predictedChargingStops() != null ? request.predictedChargingStops() : 0);
        fields.put("encodedPolyline", blankToNull(request.encodedPolyline()));
        fields.put("waypointsSummary", canonicalJsonValue(request.waypointsSummary()));
        fields.put("confidenceLevel",
                (request.confidenceLevel() != null ? request.confidenceLevel() : ConfidenceLevel.MEDIUM).name());
        fields.put("selected", request.selected());
        fields.put("clientUpdatedAt", instant(request.clientUpdatedAt()));
        return sha256(fields);
    }

    private static BigDecimal reqOrNull(BigDecimal v) {
        return v;
    }

    private static Object canonicalJsonValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            TreeMap<String, Object> sorted = new TreeMap<>();
            node.properties().forEach(entry -> sorted.put(entry.getKey(), canonicalJsonValue(entry.getValue())));
            return sorted;
        }
        if (node.isArray()) {
            List<Object> items = new ArrayList<>(node.size());
            for (JsonNode child : node) {
                items.add(canonicalJsonValue(child));
            }
            return items;
        }
        if (node.isNumber()) {
            BigDecimal dec = node.decimalValue();
            if (dec.compareTo(BigDecimal.ZERO) == 0) {
                return "0";
            }
            return dec.stripTrailingZeros().toPlainString();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.asString();
    }

    private static String sha256(Map<String, Object> canonical) {
        try {
            String json = CANONICAL_MAPPER.writeValueAsString(canonical);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(json.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private static String uuid(UUID id) {
        return id == null ? null : id.toString();
    }

    private static String upperBlankToNull(String value) {
        String s = blankToNull(value);
        return s == null ? null : s.toUpperCase(Locale.ROOT);
    }

    private static String scale(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP).toPlainString();
    }

    private static String instant(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MICROS).toString();
    }
}
