package com.evora.backend.service;

import com.evora.backend.config.DatabaseBacked;
import com.evora.backend.dto.insight.DataProvenance;
import com.evora.backend.dto.session.ChargingSessionSummaryResponse;
import com.evora.backend.exception.ResourceNotFoundException;
import com.evora.backend.repository.ChargingSessionSummaryQueries;
import com.evora.backend.repository.ChargingSessionSummaryQueries.Totals;
import com.evora.backend.repository.VehicleRepository;
import com.evora.backend.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read-only charging totals; the window rules are the same as the battery insights (30 days by default). */
@Service
@DatabaseBacked
public class ChargingSessionSummaryService {

    private final ChargingSessionSummaryQueries queries;
    private final VehicleRepository vehicles;

    public ChargingSessionSummaryService(ChargingSessionSummaryQueries queries, VehicleRepository vehicles) {
        this.queries = queries;
        this.vehicles = vehicles;
    }

    @Transactional(readOnly = true)
    public ChargingSessionSummaryResponse summary(AuthenticatedUser user, UUID vehicleId, Instant from, Instant to) {
        if (vehicleId != null && vehicles.findByIdAndUserIdAndDeletedAtIsNull(vehicleId, user.id()).isEmpty()) {
            throw new ResourceNotFoundException("Vehicle");
        }
        BatteryInsightService.Window window = BatteryInsightService.window(from, to);
        Totals t = queries.completedTotals(user.id(), vehicleId, window.from(), window.to());
        BigDecimal average = t.bothSessions() == 0 || t.bothEnergyKwh().signum() == 0 ? null
                : t.bothCostInr().divide(t.bothEnergyKwh(), 2, RoundingMode.HALF_UP);
        ChargingSessionSummaryResponse.CompletedTotals completed = new ChargingSessionSummaryResponse.CompletedTotals(
                t.sessions(),
                queries.completedBySource(user.id(), vehicleId, window.from(), window.to()),
                t.energyKwh(), t.energySessions(),
                t.energySessions() == 0 ? null : DataProvenance.weakest(t.energyEstimated(), t.energyManual()),
                t.costInr(), t.costSessions(),
                t.costSessions() == 0 ? null : DataProvenance.weakest(t.costEstimated(), t.costManual()),
                average, t.bothSessions());
        return new ChargingSessionSummaryResponse(vehicleId, window.from(), window.to(),
                queries.countByStatus(user.id(), vehicleId, window.from(), window.to()), completed);
    }
}
