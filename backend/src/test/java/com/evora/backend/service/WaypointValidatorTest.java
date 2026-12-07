package com.evora.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evora.backend.exception.InvalidRequestException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Unit verification for {@link WaypointValidator} schema v1 rules. */
class WaypointValidatorTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void acceptsValidSchemaV1AndNormalizesCoordinates() {
        UUID stationId = UUID.randomUUID();
        JsonNode valid = MAPPER.readTree("""
                {
                  "schemaVersion": 1,
                  "waypoints": [
                    {"sequence": 0, "type": "ORIGIN", "latitude": 9.93123349, "longitude": 76.26730412, "name": " Kochi ", "socPct": 85},
                    {"sequence": 1, "type": "CHARGING_STOP", "latitude": 10.0261, "longitude": 76.3125, "stationId": "%s", "socPct": 80, "chargeDurationMinutes": 25},
                    {"sequence": 2, "type": "WAYPOINT", "latitude": 10.05, "longitude": 76.8},
                    {"sequence": 3, "type": "DESTINATION", "latitude": 10.0889, "longitude": 77.0595, "socPct": 22.5}
                  ]
                }
                """.formatted(stationId));

        String json = WaypointValidator.validateAndSerialize(valid);
        assertThat(json).contains("\"schemaVersion\":1");
        assertThat(json).contains("\"latitude\":9.931233");
        assertThat(json).contains("\"name\":\"Kochi\"");
        assertThat(json).contains(stationId.toString());
    }

    @Test
    void rejectsUnsupportedSchemaVersion() {
        assertInvalid("""
                {"schemaVersion": 2, "waypoints": [
                  {"sequence": 0, "type": "ORIGIN", "latitude": 10, "longitude": 76},
                  {"sequence": 1, "type": "DESTINATION", "latitude": 11, "longitude": 77}
                ]}""", "waypointsSummary.schemaVersion");
        assertInvalid("""
                {"waypoints": [
                  {"sequence": 0, "type": "ORIGIN", "latitude": 10, "longitude": 76},
                  {"sequence": 1, "type": "DESTINATION", "latitude": 11, "longitude": 77}
                ]}""", "waypointsSummary.schemaVersion");
    }

    @Test
    void rejectsOutOfOrderOrDuplicateEndpointsOrOver100OrOver64KiB() {
        assertInvalid("""
                {"schemaVersion": 1, "waypoints": [
                  {"sequence": 0, "type": "ORIGIN", "latitude": 10, "longitude": 76}
                ]}""", "waypointsSummary.waypoints");

        assertInvalid("""
                {"schemaVersion": 1, "waypoints": [
                  {"sequence": 0, "type": "WAYPOINT", "latitude": 10, "longitude": 76},
                  {"sequence": 1, "type": "DESTINATION", "latitude": 11, "longitude": 77}
                ]}""", "waypointsSummary.waypoints[0].type");

        assertInvalid("""
                {"schemaVersion": 1, "waypoints": [
                  {"sequence": 0, "type": "ORIGIN", "latitude": 10, "longitude": 76},
                  {"sequence": 1, "type": "ORIGIN", "latitude": 10.5, "longitude": 76.5},
                  {"sequence": 2, "type": "DESTINATION", "latitude": 11, "longitude": 77}
                ]}""", "waypointsSummary.waypoints[1].type");

        assertInvalid("""
                {"schemaVersion": 1, "waypoints": [
                  {"sequence": 2, "type": "ORIGIN", "latitude": 10, "longitude": 76},
                  {"sequence": 1, "type": "DESTINATION", "latitude": 11, "longitude": 77}
                ]}""", "waypointsSummary.waypoints[1].sequence");

        assertInvalid("""
                {"schemaVersion": 1, "waypoints": [
                  {"sequence": 0, "type": "ORIGIN", "latitude": 91, "longitude": 76},
                  {"sequence": 1, "type": "DESTINATION", "latitude": 11, "longitude": 77}
                ]}""", "waypointsSummary.waypoints[0].latitude");

        StringBuilder tooMany = new StringBuilder("{\"schemaVersion\": 1, \"waypoints\": [");
        for (int i = 0; i < 101; i++) {
            String type = i == 0 ? "ORIGIN" : (i == 100 ? "DESTINATION" : "WAYPOINT");
            if (i > 0) {
                tooMany.append(',');
            }
            tooMany.append("{\"sequence\": ").append(i).append(", \"type\": \"").append(type)
                    .append("\", \"latitude\": 10.0, \"longitude\": 76.0}");
        }
        tooMany.append("]}");
        assertInvalid(tooMany.toString(), "waypointsSummary.waypoints");

        // 100 waypoints with valid 180-char 3-byte UTF-8 names stays under 100 items & 180 chars/name, but exceeds 64 KiB bytes.
        String multiByteName = "\u0905".repeat(180);
        String stationId = UUID.randomUUID().toString();
        StringBuilder oversizedBytes = new StringBuilder("{\"schemaVersion\": 1, \"waypoints\": [");
        for (int i = 0; i < 100; i++) {
            String type = i == 0 ? "ORIGIN" : (i == 99 ? "DESTINATION" : "WAYPOINT");
            if (i > 0) {
                oversizedBytes.append(',');
            }
            oversizedBytes.append("{\"sequence\": ").append(i).append(", \"type\": \"").append(type)
                    .append("\", \"latitude\": 10.123456, \"longitude\": 76.123456, \"name\": \"")
                    .append(multiByteName).append("\", \"stationId\": \"").append(stationId)
                    .append("\", \"socPct\": 55.25, \"chargeDurationMinutes\": 25}");
        }
        oversizedBytes.append("]}");
        assertInvalid(oversizedBytes.toString(), "waypointsSummary");
    }

    private static void assertInvalid(String json, String expectedField) {
        JsonNode node = MAPPER.readTree(json);
        assertThatThrownBy(() -> WaypointValidator.validateAndSerialize(node))
                .isInstanceOf(InvalidRequestException.class)
                .satisfies(ex -> assertThat(((InvalidRequestException) ex).getField()).isEqualTo(expectedField));
    }
}
