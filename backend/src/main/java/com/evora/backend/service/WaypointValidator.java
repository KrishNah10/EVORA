package com.evora.backend.service;

import static com.evora.backend.service.RequestValues.blankToNull;
import static com.evora.backend.service.RequestValues.coordinate;

import com.evora.backend.exception.InvalidRequestException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Validates and canonicalizes {@code waypoints_summary_json} against EVORA Waypoint Schema {@code v1}.
 * <ul>
 *   <li>Explicit {@code schemaVersion == 1}; unsupported or missing versions are rejected.</li>
 *   <li>Typed {@code waypoints} array with 2 to 100 entries.</li>
 *   <li>Strictly increasing integer {@code sequence >= 0}.</li>
 *   <li>First entry must be {@code ORIGIN}, last entry must be {@code DESTINATION}; no duplicate endpoints.</li>
 *   <li>Valid finite WGS84 coordinates and optional {@code name}, {@code stationId}, {@code socPct},
 *       {@code chargeDurationMinutes}.</li>
 *   <li>Maximum serialized UTF-8 payload size of 64 KiB (65,536 bytes).</li>
 * </ul>
 */
final class WaypointValidator {

    static final int SUPPORTED_SCHEMA_VERSION = 1;
    static final int MIN_WAYPOINTS = 2;
    static final int MAX_WAYPOINTS = 100;
    static final int MAX_PAYLOAD_BYTES = 64 * 1024;
    static final int MAX_NAME_LENGTH = 180;
    static final int MAX_CHARGE_DURATION_MINUTES = 1440;

    private static final BigDecimal MIN_LAT = new BigDecimal("-90");
    private static final BigDecimal MAX_LAT = new BigDecimal("90");
    private static final BigDecimal MIN_LON = new BigDecimal("-180");
    private static final BigDecimal MAX_LON = new BigDecimal("180");
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final Set<String> VALID_TYPES = Set.of("ORIGIN", "CHARGING_STOP", "WAYPOINT", "DESTINATION");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WaypointValidator() {
    }

    static String validateAndSerialize(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isObject()) {
            throw new InvalidRequestException("waypointsSummary", "must be a JSON object matching waypoint schema v1");
        }
        if (node.toString().getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new InvalidRequestException("waypointsSummary", "must be at most 64 KiB");
        }
        JsonNode versionNode = node.get("schemaVersion");
        if (versionNode == null || !versionNode.isIntegralNumber() || versionNode.asInt() != SUPPORTED_SCHEMA_VERSION) {
            throw new InvalidRequestException(
                    "waypointsSummary.schemaVersion", "must equal supported version " + SUPPORTED_SCHEMA_VERSION);
        }

        JsonNode arrayNode = node.get("waypoints");
        if (arrayNode == null || !arrayNode.isArray()) {
            throw new InvalidRequestException("waypointsSummary.waypoints", "must be an array of waypoints");
        }
        int size = arrayNode.size();
        if (size < MIN_WAYPOINTS || size > MAX_WAYPOINTS) {
            throw new InvalidRequestException(
                    "waypointsSummary.waypoints",
                    "must contain between " + MIN_WAYPOINTS + " and " + MAX_WAYPOINTS + " waypoints");
        }

        List<Map<String, Object>> normalizedWaypoints = new ArrayList<>(size);
        long previousSequence = -1L;
        for (int i = 0; i < size; i++) {
            String prefix = "waypointsSummary.waypoints[" + i + "]";
            JsonNode item = arrayNode.get(i);
            if (item == null || !item.isObject()) {
                throw new InvalidRequestException(prefix, "must be a waypoint JSON object");
            }

            long seq = requireSequence(item.get("sequence"), prefix + ".sequence", previousSequence);
            previousSequence = seq;

            String type = requireType(item.get("type"), prefix + ".type", i, size);
            BigDecimal latitude = requireRange(item.get("latitude"), prefix + ".latitude", MIN_LAT, MAX_LAT);
            BigDecimal longitude = requireRange(item.get("longitude"), prefix + ".longitude", MIN_LON, MAX_LON);

            Map<String, Object> wp = new LinkedHashMap<>();
            wp.put("sequence", seq);
            wp.put("type", type);
            wp.put("latitude", coordinate(latitude));
            wp.put("longitude", coordinate(longitude));

            String name = optionalName(item.get("name"), prefix + ".name");
            if (name != null) {
                wp.put("name", name);
            }
            String stationId = optionalUuid(item.get("stationId"), prefix + ".stationId");
            if (stationId != null) {
                wp.put("stationId", stationId);
            }
            BigDecimal socPct = optionalRange(item.get("socPct"), prefix + ".socPct", ZERO, HUNDRED);
            if (socPct != null) {
                wp.put("socPct", socPct);
            }
            Integer duration = optionalDuration(item.get("chargeDurationMinutes"), prefix + ".chargeDurationMinutes");
            if (duration != null) {
                wp.put("chargeDurationMinutes", duration);
            }
            normalizedWaypoints.add(wp);
        }

        Map<String, Object> canonicalRoot = new LinkedHashMap<>();
        canonicalRoot.put("schemaVersion", SUPPORTED_SCHEMA_VERSION);
        canonicalRoot.put("waypoints", normalizedWaypoints);
        String json = MAPPER.writeValueAsString(canonicalRoot);
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new InvalidRequestException("waypointsSummary", "must be at most 64 KiB");
        }
        return json;
    }

    private static long requireSequence(JsonNode node, String field, long previous) {
        if (node == null || !node.isIntegralNumber()) {
            throw new InvalidRequestException(field, "must be a non-negative integer");
        }
        long seq = node.asLong();
        if (seq < 0 || seq <= previous) {
            throw new InvalidRequestException(field, "must be strictly increasing from 0");
        }
        return seq;
    }

    private static String requireType(JsonNode node, String field, int index, int size) {
        if (node == null || !node.isString()) {
            throw new InvalidRequestException(field, "must be one of ORIGIN, CHARGING_STOP, WAYPOINT, DESTINATION");
        }
        String type = node.asString();
        if (!VALID_TYPES.contains(type)) {
            throw new InvalidRequestException(field, "must be one of ORIGIN, CHARGING_STOP, WAYPOINT, DESTINATION");
        }
        if (index == 0 && !"ORIGIN".equals(type)) {
            throw new InvalidRequestException(field, "first waypoint must have type ORIGIN");
        }
        if (index == size - 1 && !"DESTINATION".equals(type)) {
            throw new InvalidRequestException(field, "last waypoint must have type DESTINATION");
        }
        if (index > 0 && index < size - 1 && ("ORIGIN".equals(type) || "DESTINATION".equals(type))) {
            throw new InvalidRequestException(
                    field, "ORIGIN must appear only first and DESTINATION must appear only last");
        }
        return type;
    }

    private static BigDecimal requireRange(JsonNode node, String field, BigDecimal min, BigDecimal max) {
        if (node == null || !node.isNumber()) {
            throw new InvalidRequestException(field, "must be a number between " + min + " and " + max);
        }
        BigDecimal value = node.decimalValue();
        if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
            throw new InvalidRequestException(field, "must be between " + min + " and " + max);
        }
        return value;
    }

    private static BigDecimal optionalRange(JsonNode node, String field, BigDecimal min, BigDecimal max) {
        if (node == null || node.isNull()) {
            return null;
        }
        return requireRange(node, field, min, max);
    }

    private static String optionalName(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isString()) {
            throw new InvalidRequestException(field, "must be a non-blank string");
        }
        String stripped = blankToNull(node.asString());
        if (stripped == null) {
            throw new InvalidRequestException(field, "must not be blank");
        }
        if (stripped.length() > MAX_NAME_LENGTH) {
            throw new InvalidRequestException(field, "must be at most " + MAX_NAME_LENGTH + " characters");
        }
        return stripped;
    }

    private static String optionalUuid(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isString()) {
            throw new InvalidRequestException(field, "must be a UUID string");
        }
        try {
            return UUID.fromString(node.asString().strip()).toString();
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(field, "must be a valid UUID");
        }
    }

    private static Integer optionalDuration(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isIntegralNumber()) {
            throw new InvalidRequestException(field, "must be an integer between 0 and " + MAX_CHARGE_DURATION_MINUTES);
        }
        int minutes = node.asInt();
        if (minutes < 0 || minutes > MAX_CHARGE_DURATION_MINUTES) {
            throw new InvalidRequestException(field, "must be between 0 and " + MAX_CHARGE_DURATION_MINUTES);
        }
        return minutes;
    }
}
