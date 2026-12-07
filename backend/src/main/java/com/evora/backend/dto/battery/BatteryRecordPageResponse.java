package com.evora.backend.dto.battery;

import java.util.List;

/**
 * Readings in time order.
 *
 * @param records   oldest first
 * @param truncated more readings matched than were returned; ask again from the last {@code recordedAt}
 */
public record BatteryRecordPageResponse(List<BatteryRecordResponse> records, boolean truncated) {
}
