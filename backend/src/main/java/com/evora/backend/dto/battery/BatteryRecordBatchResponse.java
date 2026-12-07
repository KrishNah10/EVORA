package com.evora.backend.dto.battery;

import java.util.List;

/**
 * Result of a batch upload.
 *
 * @param records the stored readings, in request order
 * @param created how many readings were new; the rest had already been stored by an earlier upload
 */
public record BatteryRecordBatchResponse(List<BatteryRecordResponse> records, int created) {
}
