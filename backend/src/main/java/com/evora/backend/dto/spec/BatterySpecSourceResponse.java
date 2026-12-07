package com.evora.backend.dto.spec;

import com.evora.backend.entity.VehicleBatterySpecSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/** The manufacturer document behind catalogue values, and which values it supports. */
public record BatterySpecSourceResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String url,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String title,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) String publisher,
        @Schema(nullable = true) LocalDate publishedOn,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) LocalDate verifiedOn,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) List<String> fieldsCovered,
        @Schema(nullable = true) String evidenceNote) {

    public static BatterySpecSourceResponse from(VehicleBatterySpecSource source) {
        return new BatterySpecSourceResponse(
                source.getSourceUrl(),
                source.getSourceTitle(),
                source.getPublisher(),
                source.getPublishedOn(),
                source.getVerifiedOn(),
                Arrays.stream(source.getFieldsCovered().split(",")).map(String::strip).filter(f -> !f.isEmpty()).toList(),
                source.getEvidenceNote());
    }
}
