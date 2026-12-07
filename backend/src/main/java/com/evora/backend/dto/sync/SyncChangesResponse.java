package com.evora.backend.dto.sync;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Cursor-paginated incremental sync response for the authenticated user.
 * When {@code fullResyncRequired} is {@code true}, the client must reset its local sync cursor to
 * {@code 0} and fetch changes from the beginning while preserving any local unsynced outbox mutations.
 */
public record SyncChangesResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) long requestedCursor,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) long nextCursor,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) long latestCursor,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) long minAvailableCursor,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) boolean hasMore,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) boolean fullResyncRequired,
        @Schema(nullable = true) String fullResyncReason,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = false) List<SyncChangeItemResponse> changes) {
}
