package com.evora.backend.dto.battery;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A batch of battery readings, as uploaded by a client catching up after being offline. The whole batch is
 * stored or, if any reading is invalid, nothing is.
 */
public record CreateBatteryRecordsRequest(
        @NotNull @Size(min = 1, max = CreateBatteryRecordsRequest.MAX_RECORDS) List<@NotNull @Valid BatteryRecordInput> records) {

    public static final int MAX_RECORDS = 500;
}
