package com.evora.backend.dto.spec;

import com.evora.backend.entity.VehicleBatterySpecSource;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/** The manufacturer document behind catalogue values, and which values it supports. */
public record BatterySpecSourceResponse(
        String url,
        String title,
        String publisher,
        LocalDate publishedOn,
        LocalDate verifiedOn,
        List<String> fieldsCovered,
        String evidenceNote) {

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
