package com.evora.backend.dto.sync;

import com.evora.backend.dto.battery.BatteryRecordResponse;
import com.evora.backend.dto.journey.JourneyResponse;
import com.evora.backend.dto.journey.JourneyRouteResponse;
import com.evora.backend.dto.profile.ProfileResponse;
import com.evora.backend.dto.session.ChargingSessionResponse;
import com.evora.backend.dto.vehicle.VehicleResponse;
import com.evora.backend.entity.enums.SyncEntityType;
import com.evora.backend.entity.enums.SyncOperation;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * One ordered entry from the durable incremental sync feed.
 * Exactly the payload field matching {@code entityType} is non-null when {@code operation == UPSERT}
 * and the entity still exists; all typed payload fields are {@code null} for {@code DELETE} tombstones.
 */
public record SyncChangeItemResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) long changeSeq,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) SyncEntityType entityType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) UUID entityId,
        @Schema(nullable = true) UUID parentId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) SyncOperation operation,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) long syncVersion,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) boolean deleted,
        @Schema(nullable = true) Instant deletedAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) Instant occurredAt,
        @Schema(nullable = true) ProfileResponse profile,
        @Schema(nullable = true) VehicleResponse vehicle,
        @Schema(nullable = true) JourneyResponse journey,
        @Schema(nullable = true) JourneyRouteResponse journeyRoute,
        @Schema(nullable = true) ChargingSessionResponse chargingSession,
        @Schema(nullable = true) BatteryRecordResponse batteryRecord) {
}
