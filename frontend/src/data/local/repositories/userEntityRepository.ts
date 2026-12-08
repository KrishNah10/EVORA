import type {
  BatteryRecordResponse,
  ChargingSessionResponse,
  JourneyResponse,
  JourneyRouteResponse,
  ProfileResponse,
  SyncChangesResponse,
  VehicleResponse,
} from '../../../services/api/schemas';
import {
  ANONYMOUS_DRAFT_OWNER,
  type DatabaseExecutor,
  type SyncMetaRow,
} from '../types';

function mapProfile(r: Record<string, unknown>): ProfileResponse {
  return {
    id: String(r.id),
    displayName: (r.display_name as string | null) ?? null,
    preferredDistanceUnit: r.preferred_distance_unit as ProfileResponse['preferredDistanceUnit'],
    preferredCurrency: String(r.preferred_currency),
    timezone: String(r.timezone),
    syncVersion: Number(r.sync_version),
    changeSeq: Number(r.change_seq),
    clientUpdatedAt: (r.client_updated_at as string | null) ?? null,
    createdAt: String(r.created_at),
    updatedAt: String(r.updated_at),
  };
}

function mapVehicle(r: Record<string, unknown>): VehicleResponse {
  return {
    id: String(r.id),
    batterySpecId: String(r.battery_spec_id),
    nickname: String(r.nickname),
    registrationNumber: (r.registration_number as string | null) ?? null,
    vin: (r.vin as string | null) ?? null,
    telemetryCapability: r.telemetry_capability as VehicleResponse['telemetryCapability'],
    telemetryProvider: (r.telemetry_provider as string | null) ?? null,
    minReserveSocPct: Number(r.min_reserve_soc_pct),
    targetChargeSocPct: Number(r.target_charge_soc_pct),
    defaultVehicle: Number(r.default_vehicle) === 1,
    vehicleStatus: r.vehicle_status as VehicleResponse['vehicleStatus'],
    syncVersion: Number(r.sync_version),
    changeSeq: Number(r.change_seq),
    clientUpdatedAt: (r.client_updated_at as string | null) ?? null,
    createdAt: String(r.created_at),
    updatedAt: String(r.updated_at),
  };
}

function mapJourney(r: Record<string, unknown>): JourneyResponse {
  return {
    id: String(r.id),
    vehicleId: String(r.vehicle_id),
    title: (r.title as string | null) ?? null,
    originName: String(r.origin_name),
    originLatitude: Number(r.origin_latitude),
    originLongitude: Number(r.origin_longitude),
    destinationName: String(r.destination_name),
    destinationLatitude: Number(r.destination_latitude),
    destinationLongitude: Number(r.destination_longitude),
    initialSocPct: Number(r.initial_soc_pct),
    initialSocSource: r.initial_soc_source as JourneyResponse['initialSocSource'],
    targetArrivalSocPct: Number(r.target_arrival_soc_pct),
    vehicleMinReserveSocPct: Number(r.vehicle_min_reserve_soc_pct),
    targetBelowReserveWarning: Number(r.target_below_reserve_warning) === 1,
    plannedDepartureAt: (r.planned_departure_at as string | null) ?? null,
    actualStartedAt: (r.actual_started_at as string | null) ?? null,
    actualCompletedAt: (r.actual_completed_at as string | null) ?? null,
    journeyStatus: r.journey_status as JourneyResponse['journeyStatus'],
    offlineCreated: Number(r.offline_created) === 1,
    syncVersion: Number(r.sync_version),
    changeSeq: Number(r.change_seq),
    clientUpdatedAt: (r.client_updated_at as string | null) ?? null,
    createdAt: String(r.created_at),
    updatedAt: String(r.updated_at),
  };
}

function mapJourneyRoute(r: Record<string, unknown>): JourneyRouteResponse {
  return {
    id: String(r.id),
    journeyId: String(r.journey_id),
    routeVersion: Number(r.route_version),
    routeSource: r.route_source as JourneyRouteResponse['routeSource'],
    totalDistanceKm: Number(r.total_distance_km),
    estimatedDurationMinutes: Number(r.estimated_duration_minutes),
    estimatedEnergyKwh: Number(r.estimated_energy_kwh),
    estimatedArrivalSocPct: Number(r.estimated_arrival_soc_pct),
    predictedChargingStops: Number(r.predicted_charging_stops),
    encodedPolyline: (r.encoded_polyline as string | null) ?? null,
    waypointsSummary: r.waypoints_summary_json
      ? (JSON.parse(String(r.waypoints_summary_json)) as JourneyRouteResponse['waypointsSummary'])
      : null,
    confidenceLevel: r.confidence_level as JourneyRouteResponse['confidenceLevel'],
    selected: Number(r.selected) === 1,
    syncVersion: Number(r.sync_version),
    changeSeq: Number(r.change_seq),
    clientUpdatedAt: (r.client_updated_at as string | null) ?? null,
    createdAt: String(r.created_at),
    updatedAt: String(r.updated_at),
  };
}

function mapChargingSession(r: Record<string, unknown>): ChargingSessionResponse {
  return {
    id: String(r.id),
    vehicleId: String(r.vehicle_id),
    journeyId: (r.journey_id as string | null) ?? null,
    stationId: (r.station_id as string | null) ?? null,
    connectorId: (r.connector_id as string | null) ?? null,
    adHocLocationName: (r.ad_hoc_location_name as string | null) ?? null,
    sessionStatus: r.session_status as ChargingSessionResponse['sessionStatus'],
    dataSource: r.data_source as ChargingSessionResponse['dataSource'],
    startedAt: (r.started_at as string | null) ?? null,
    endedAt: (r.ended_at as string | null) ?? null,
    startSocPct: r.start_soc_pct !== null ? Number(r.start_soc_pct) : null,
    endSocPct: r.end_soc_pct !== null ? Number(r.end_soc_pct) : null,
    energyDeliveredKwh:
      r.energy_delivered_kwh !== null ? Number(r.energy_delivered_kwh) : null,
    peakPowerKw: r.peak_power_kw !== null ? Number(r.peak_power_kw) : null,
    totalCostInr: r.total_cost_inr !== null ? Number(r.total_cost_inr) : null,
    syncVersion: Number(r.sync_version),
    changeSeq: Number(r.change_seq),
    clientUpdatedAt: (r.client_updated_at as string | null) ?? null,
    createdAt: String(r.created_at),
    updatedAt: String(r.updated_at),
  };
}

function mapBatteryRecord(r: Record<string, unknown>): BatteryRecordResponse {
  return {
    id: String(r.id),
    vehicleId: String(r.vehicle_id),
    journeyId: (r.journey_id as string | null) ?? null,
    journeyRouteId: (r.journey_route_id as string | null) ?? null,
    recordedAt: String(r.recorded_at),
    dataSource: r.data_source as BatteryRecordResponse['dataSource'],
    socPct: Number(r.soc_pct),
    sohPct: r.soh_pct !== null ? Number(r.soh_pct) : null,
    estimatedRemainingRangeKm:
      r.estimated_remaining_range_km !== null
        ? Number(r.estimated_remaining_range_km)
        : null,
    odometerKm: r.odometer_km !== null ? Number(r.odometer_km) : null,
    distanceDeltaKm: r.distance_delta_km !== null ? Number(r.distance_delta_km) : null,
    energyConsumedKwh:
      r.energy_consumed_kwh !== null ? Number(r.energy_consumed_kwh) : null,
    avgConsumptionWhPerKm:
      r.avg_consumption_wh_per_km !== null ? Number(r.avg_consumption_wh_per_km) : null,
    batteryTempCelsius:
      r.battery_temp_celsius !== null ? Number(r.battery_temp_celsius) : null,
    ambientTempCelsius:
      r.ambient_temp_celsius !== null ? Number(r.ambient_temp_celsius) : null,
    latitude: r.latitude !== null ? Number(r.latitude) : null,
    longitude: r.longitude !== null ? Number(r.longitude) : null,
    changeSeq: Number(r.change_seq),
    clientUpdatedAt: (r.client_updated_at as string | null) ?? null,
    createdAt: String(r.created_at),
  };
}

export async function upsertProfileRow(
  db: DatabaseExecutor,
  ownerSub: string,
  p: ProfileResponse,
  pendingSync: 0 | 1 = 0,
): Promise<void> {
  await db.runAsync(
    `INSERT INTO local_user_profiles (
      owner_sub, id, display_name, preferred_distance_unit, preferred_currency,
      timezone, sync_version, change_seq, pending_sync, client_updated_at, created_at, updated_at, deleted_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)
    ON CONFLICT(owner_sub) DO UPDATE SET
      id = excluded.id,
      display_name = excluded.display_name,
      preferred_distance_unit = excluded.preferred_distance_unit,
      preferred_currency = excluded.preferred_currency,
      timezone = excluded.timezone,
      sync_version = excluded.sync_version,
      change_seq = excluded.change_seq,
      pending_sync = excluded.pending_sync,
      client_updated_at = excluded.client_updated_at,
      updated_at = excluded.updated_at,
      deleted_at = NULL`,
    [
      ownerSub,
      p.id,
      p.displayName ?? null,
      p.preferredDistanceUnit,
      p.preferredCurrency,
      p.timezone,
      p.syncVersion,
      p.changeSeq,
      pendingSync,
      p.clientUpdatedAt ?? null,
      p.createdAt,
      p.updatedAt,
    ],
  );
}

export async function upsertVehicleRow(
  db: DatabaseExecutor,
  ownerSub: string,
  v: VehicleResponse,
  pendingSync: 0 | 1 = 0,
): Promise<void> {
  if (v.defaultVehicle) {
    await db.runAsync(
      `UPDATE local_vehicles SET default_vehicle = 0 WHERE owner_sub = ? AND id <> ?`,
      [ownerSub, v.id],
    );
  }
  await db.runAsync(
    `INSERT INTO local_vehicles (
      owner_sub, id, battery_spec_id, nickname, registration_number, vin,
      telemetry_capability, telemetry_provider, min_reserve_soc_pct, target_charge_soc_pct,
      default_vehicle, vehicle_status, sync_version, change_seq, pending_sync,
      client_updated_at, created_at, updated_at, deleted_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)
    ON CONFLICT(owner_sub, id) DO UPDATE SET
      battery_spec_id = excluded.battery_spec_id,
      nickname = excluded.nickname,
      registration_number = excluded.registration_number,
      vin = excluded.vin,
      telemetry_capability = excluded.telemetry_capability,
      telemetry_provider = excluded.telemetry_provider,
      min_reserve_soc_pct = excluded.min_reserve_soc_pct,
      target_charge_soc_pct = excluded.target_charge_soc_pct,
      default_vehicle = excluded.default_vehicle,
      vehicle_status = excluded.vehicle_status,
      sync_version = excluded.sync_version,
      change_seq = excluded.change_seq,
      pending_sync = excluded.pending_sync,
      client_updated_at = excluded.client_updated_at,
      updated_at = excluded.updated_at,
      deleted_at = NULL`,
    [
      ownerSub,
      v.id,
      v.batterySpecId,
      v.nickname,
      v.registrationNumber ?? null,
      v.vin ?? null,
      v.telemetryCapability,
      v.telemetryProvider ?? null,
      v.minReserveSocPct,
      v.targetChargeSocPct,
      v.defaultVehicle ? 1 : 0,
      v.vehicleStatus,
      v.syncVersion,
      v.changeSeq,
      pendingSync,
      v.clientUpdatedAt ?? null,
      v.createdAt,
      v.updatedAt,
    ],
  );
}

export async function upsertJourneyRow(
  db: DatabaseExecutor,
  ownerSub: string,
  j: JourneyResponse,
  pendingSync: 0 | 1 = 0,
): Promise<void> {
  await db.runAsync(
    `INSERT INTO local_journeys (
      owner_sub, id, vehicle_id, title, origin_name, origin_latitude, origin_longitude,
      destination_name, destination_latitude, destination_longitude,
      initial_soc_pct, initial_soc_source, target_arrival_soc_pct,
      vehicle_min_reserve_soc_pct, target_below_reserve_warning,
      planned_departure_at, actual_started_at, actual_completed_at,
      journey_status, offline_created, sync_version, change_seq, pending_sync,
      client_updated_at, created_at, updated_at, deleted_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)
    ON CONFLICT(owner_sub, id) DO UPDATE SET
      vehicle_id = excluded.vehicle_id,
      title = excluded.title,
      origin_name = excluded.origin_name,
      origin_latitude = excluded.origin_latitude,
      origin_longitude = excluded.origin_longitude,
      destination_name = excluded.destination_name,
      destination_latitude = excluded.destination_latitude,
      destination_longitude = excluded.destination_longitude,
      initial_soc_pct = excluded.initial_soc_pct,
      initial_soc_source = excluded.initial_soc_source,
      target_arrival_soc_pct = excluded.target_arrival_soc_pct,
      vehicle_min_reserve_soc_pct = excluded.vehicle_min_reserve_soc_pct,
      target_below_reserve_warning = excluded.target_below_reserve_warning,
      planned_departure_at = excluded.planned_departure_at,
      actual_started_at = excluded.actual_started_at,
      actual_completed_at = excluded.actual_completed_at,
      journey_status = excluded.journey_status,
      offline_created = excluded.offline_created,
      sync_version = excluded.sync_version,
      change_seq = excluded.change_seq,
      pending_sync = excluded.pending_sync,
      client_updated_at = excluded.client_updated_at,
      updated_at = excluded.updated_at,
      deleted_at = NULL`,
    [
      ownerSub,
      j.id,
      j.vehicleId,
      j.title ?? null,
      j.originName,
      j.originLatitude,
      j.originLongitude,
      j.destinationName,
      j.destinationLatitude,
      j.destinationLongitude,
      j.initialSocPct,
      j.initialSocSource,
      j.targetArrivalSocPct,
      j.vehicleMinReserveSocPct,
      j.targetBelowReserveWarning ? 1 : 0,
      j.plannedDepartureAt ?? null,
      j.actualStartedAt ?? null,
      j.actualCompletedAt ?? null,
      j.journeyStatus,
      j.offlineCreated ? 1 : 0,
      j.syncVersion,
      j.changeSeq,
      pendingSync,
      j.clientUpdatedAt ?? null,
      j.createdAt,
      j.updatedAt,
    ],
  );
}

export async function upsertJourneyRouteRow(
  db: DatabaseExecutor,
  ownerSub: string,
  r: JourneyRouteResponse,
  pendingSync: 0 | 1 = 0,
): Promise<void> {
  if (r.selected) {
    await db.runAsync(
      `UPDATE local_journey_routes SET selected = 0 WHERE owner_sub = ? AND journey_id = ? AND id <> ?`,
      [ownerSub, r.journeyId, r.id],
    );
  }
  await db.runAsync(
    `INSERT INTO local_journey_routes (
      owner_sub, id, journey_id, route_version, route_source,
      total_distance_km, estimated_duration_minutes, estimated_energy_kwh,
      estimated_arrival_soc_pct, predicted_charging_stops, encoded_polyline,
      waypoints_summary_json, confidence_level, selected, sync_version, change_seq,
      pending_sync, client_updated_at, created_at, updated_at, deleted_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)
    ON CONFLICT(owner_sub, id) DO UPDATE SET
      journey_id = excluded.journey_id,
      route_version = excluded.route_version,
      route_source = excluded.route_source,
      total_distance_km = excluded.total_distance_km,
      estimated_duration_minutes = excluded.estimated_duration_minutes,
      estimated_energy_kwh = excluded.estimated_energy_kwh,
      estimated_arrival_soc_pct = excluded.estimated_arrival_soc_pct,
      predicted_charging_stops = excluded.predicted_charging_stops,
      encoded_polyline = excluded.encoded_polyline,
      waypoints_summary_json = excluded.waypoints_summary_json,
      confidence_level = excluded.confidence_level,
      selected = excluded.selected,
      sync_version = excluded.sync_version,
      change_seq = excluded.change_seq,
      pending_sync = excluded.pending_sync,
      client_updated_at = excluded.client_updated_at,
      updated_at = excluded.updated_at,
      deleted_at = NULL`,
    [
      ownerSub,
      r.id,
      r.journeyId,
      r.routeVersion,
      r.routeSource,
      r.totalDistanceKm,
      r.estimatedDurationMinutes,
      r.estimatedEnergyKwh,
      r.estimatedArrivalSocPct,
      r.predictedChargingStops,
      r.encodedPolyline ?? null,
      r.waypointsSummary ? JSON.stringify(r.waypointsSummary) : null,
      r.confidenceLevel,
      r.selected ? 1 : 0,
      r.syncVersion,
      r.changeSeq,
      pendingSync,
      r.clientUpdatedAt ?? null,
      r.createdAt,
      r.updatedAt,
    ],
  );
}

export async function upsertChargingSessionRow(
  db: DatabaseExecutor,
  ownerSub: string,
  s: ChargingSessionResponse,
  pendingSync: 0 | 1 = 0,
): Promise<void> {
  await db.runAsync(
    `INSERT INTO local_charging_sessions (
      owner_sub, id, vehicle_id, journey_id, station_id, connector_id,
      ad_hoc_location_name, session_status, data_source, started_at, ended_at,
      start_soc_pct, end_soc_pct, energy_delivered_kwh, peak_power_kw, total_cost_inr,
      sync_version, change_seq, pending_sync, client_updated_at, created_at, updated_at, deleted_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL)
    ON CONFLICT(owner_sub, id) DO UPDATE SET
      vehicle_id = excluded.vehicle_id,
      journey_id = excluded.journey_id,
      station_id = excluded.station_id,
      connector_id = excluded.connector_id,
      ad_hoc_location_name = excluded.ad_hoc_location_name,
      session_status = excluded.session_status,
      data_source = excluded.data_source,
      started_at = excluded.started_at,
      ended_at = excluded.ended_at,
      start_soc_pct = excluded.start_soc_pct,
      end_soc_pct = excluded.end_soc_pct,
      energy_delivered_kwh = excluded.energy_delivered_kwh,
      peak_power_kw = excluded.peak_power_kw,
      total_cost_inr = excluded.total_cost_inr,
      sync_version = excluded.sync_version,
      change_seq = excluded.change_seq,
      pending_sync = excluded.pending_sync,
      client_updated_at = excluded.client_updated_at,
      updated_at = excluded.updated_at,
      deleted_at = NULL`,
    [
      ownerSub,
      s.id,
      s.vehicleId,
      s.journeyId ?? null,
      s.stationId ?? null,
      s.connectorId ?? null,
      s.adHocLocationName ?? null,
      s.sessionStatus,
      s.dataSource,
      s.startedAt ?? null,
      s.endedAt ?? null,
      s.startSocPct ?? null,
      s.endSocPct ?? null,
      s.energyDeliveredKwh ?? null,
      s.peakPowerKw ?? null,
      s.totalCostInr ?? null,
      s.syncVersion,
      s.changeSeq,
      pendingSync,
      s.clientUpdatedAt ?? null,
      s.createdAt,
      s.updatedAt,
    ],
  );
}

export async function upsertBatteryRecordRow(
  db: DatabaseExecutor,
  ownerSub: string,
  b: BatteryRecordResponse,
  pendingSync: 0 | 1 = 0,
): Promise<void> {
  await db.runAsync(
    `INSERT INTO local_battery_records (
      owner_sub, id, vehicle_id, journey_id, journey_route_id, recorded_at,
      data_source, soc_pct, soh_pct, estimated_remaining_range_km, odometer_km,
      distance_delta_km, energy_consumed_kwh, avg_consumption_wh_per_km,
      battery_temp_celsius, ambient_temp_celsius, latitude, longitude,
      change_seq, pending_sync, client_updated_at, created_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT(owner_sub, id) DO UPDATE SET
      vehicle_id = excluded.vehicle_id,
      journey_id = excluded.journey_id,
      journey_route_id = excluded.journey_route_id,
      recorded_at = excluded.recorded_at,
      data_source = excluded.data_source,
      soc_pct = excluded.soc_pct,
      soh_pct = excluded.soh_pct,
      estimated_remaining_range_km = excluded.estimated_remaining_range_km,
      odometer_km = excluded.odometer_km,
      distance_delta_km = excluded.distance_delta_km,
      energy_consumed_kwh = excluded.energy_consumed_kwh,
      avg_consumption_wh_per_km = excluded.avg_consumption_wh_per_km,
      battery_temp_celsius = excluded.battery_temp_celsius,
      ambient_temp_celsius = excluded.ambient_temp_celsius,
      latitude = excluded.latitude,
      longitude = excluded.longitude,
      change_seq = excluded.change_seq,
      pending_sync = excluded.pending_sync,
      client_updated_at = excluded.client_updated_at`,
    [
      ownerSub,
      b.id,
      b.vehicleId,
      b.journeyId ?? null,
      b.journeyRouteId ?? null,
      b.recordedAt,
      b.dataSource,
      b.socPct,
      b.sohPct ?? null,
      b.estimatedRemainingRangeKm ?? null,
      b.odometerKm ?? null,
      b.distanceDeltaKm ?? null,
      b.energyConsumedKwh ?? null,
      b.avgConsumptionWhPerKm ?? null,
      b.batteryTempCelsius ?? null,
      b.ambientTempCelsius ?? null,
      b.latitude ?? null,
      b.longitude ?? null,
      b.changeSeq,
      pendingSync,
      b.clientUpdatedAt ?? null,
      b.createdAt,
    ],
  );
}

// --- Queries (strictly owner_sub isolated & non-deleted) ---

export async function getLocalProfile(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<ProfileResponse | null> {
  const row = await db.getFirstAsync<Record<string, unknown>>(
    `SELECT * FROM local_user_profiles WHERE owner_sub = ? AND deleted_at IS NULL`,
    [ownerSub],
  );
  return row ? mapProfile(row) : null;
}

export async function listLocalVehicles(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<VehicleResponse[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM local_vehicles WHERE owner_sub = ? AND deleted_at IS NULL ORDER BY default_vehicle DESC, created_at ASC`,
    [ownerSub],
  );
  return rows.map(mapVehicle);
}

export async function listLocalJourneys(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<JourneyResponse[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM local_journeys WHERE owner_sub = ? AND deleted_at IS NULL ORDER BY updated_at DESC`,
    [ownerSub],
  );
  return rows.map(mapJourney);
}

export async function getLocalJourneyById(
  db: DatabaseExecutor,
  ownerSub: string,
  journeyId: string,
): Promise<JourneyResponse | null> {
  const row = await db.getFirstAsync<Record<string, unknown>>(
    `SELECT * FROM local_journeys WHERE owner_sub = ? AND id = ? AND deleted_at IS NULL`,
    [ownerSub, journeyId],
  );
  return row ? mapJourney(row) : null;
}

export async function listLocalRoutesForJourney(
  db: DatabaseExecutor,
  ownerSub: string,
  journeyId: string,
): Promise<JourneyRouteResponse[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM local_journey_routes WHERE owner_sub = ? AND journey_id = ? AND deleted_at IS NULL ORDER BY route_version DESC`,
    [ownerSub, journeyId],
  );
  return rows.map(mapJourneyRoute);
}

export async function listLocalChargingSessions(
  db: DatabaseExecutor,
  ownerSub: string,
  journeyId?: string,
): Promise<ChargingSessionResponse[]> {
  const rows = journeyId
    ? await db.getAllAsync<Record<string, unknown>>(
        `SELECT * FROM local_charging_sessions WHERE owner_sub = ? AND journey_id = ? AND deleted_at IS NULL ORDER BY updated_at DESC`,
        [ownerSub, journeyId],
      )
    : await db.getAllAsync<Record<string, unknown>>(
        `SELECT * FROM local_charging_sessions WHERE owner_sub = ? AND deleted_at IS NULL ORDER BY updated_at DESC`,
        [ownerSub],
      );
  return rows.map(mapChargingSession);
}

export async function listLocalBatteryRecords(
  db: DatabaseExecutor,
  ownerSub: string,
  vehicleId?: string,
): Promise<BatteryRecordResponse[]> {
  const rows = vehicleId
    ? await db.getAllAsync<Record<string, unknown>>(
        `SELECT * FROM local_battery_records WHERE owner_sub = ? AND vehicle_id = ? ORDER BY recorded_at DESC`,
        [ownerSub, vehicleId],
      )
    : await db.getAllAsync<Record<string, unknown>>(
        `SELECT * FROM local_battery_records WHERE owner_sub = ? ORDER BY recorded_at DESC`,
        [ownerSub],
      );
  return rows.map(mapBatteryRecord);
}

// --- Sync Cursor & Atomic Pull Application ---

export async function getSyncMeta(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<SyncMetaRow> {
  const row = await db.getFirstAsync<Record<string, unknown>>(
    `SELECT * FROM sync_meta WHERE owner_sub = ?`,
    [ownerSub],
  );
  if (!row) {
    return {
      ownerSub,
      syncCursor: 0,
      latestServerCursor: 0,
      lastPullAt: null,
      fullResyncRequired: false,
      fullResyncReason: null,
    };
  }
  return {
    ownerSub: String(row.owner_sub),
    syncCursor: Number(row.sync_cursor),
    latestServerCursor: Number(row.latest_server_cursor),
    lastPullAt: (row.last_pull_at as string | null) ?? null,
    fullResyncRequired: Number(row.full_resync_required) === 1,
    fullResyncReason: (row.full_resync_reason as string | null) ?? null,
  };
}

/**
 * Applies one page of `/api/v1/sync/changes` AND updates `sync_cursor` atomically inside
 * a single exclusive SQLite transaction. Force-stop mid-page rolls back cleanly.
 */
export async function applySyncChangesPageAtomic(
  db: DatabaseExecutor,
  ownerSub: string,
  page: SyncChangesResponse,
  nowIso: string = new Date().toISOString(),
): Promise<{ appliedCount: number; resetTriggered: boolean }> {
  return db.withExclusiveTransactionAsync(async (txn) => {
    if (page.fullResyncRequired) {
      // Clear server-synced records (pending_sync = 0) while strictly preserving unsynced outbox items & pending rows
      await txn.runAsync(`DELETE FROM local_battery_records WHERE owner_sub = ? AND pending_sync = 0`, [ownerSub]);
      await txn.runAsync(`DELETE FROM local_charging_sessions WHERE owner_sub = ? AND pending_sync = 0`, [ownerSub]);
      await txn.runAsync(`DELETE FROM local_journey_routes WHERE owner_sub = ? AND pending_sync = 0`, [ownerSub]);
      await txn.runAsync(`DELETE FROM local_journeys WHERE owner_sub = ? AND pending_sync = 0`, [ownerSub]);
      await txn.runAsync(`DELETE FROM local_vehicles WHERE owner_sub = ? AND pending_sync = 0`, [ownerSub]);
      await txn.runAsync(`DELETE FROM local_user_profiles WHERE owner_sub = ? AND pending_sync = 0`, [ownerSub]);
      await txn.runAsync(
        `INSERT INTO sync_meta (owner_sub, sync_cursor, latest_server_cursor, last_pull_at, full_resync_required, full_resync_reason)
         VALUES (?, 0, ?, ?, 1, ?)
         ON CONFLICT(owner_sub) DO UPDATE SET
           sync_cursor = 0,
           latest_server_cursor = excluded.latest_server_cursor,
           last_pull_at = excluded.last_pull_at,
           full_resync_required = 1,
           full_resync_reason = excluded.full_resync_reason`,
        [ownerSub, page.latestCursor, nowIso, page.fullResyncReason ?? null],
      );
      return { appliedCount: 0, resetTriggered: true };
    }

    let appliedCount = 0;
    for (const item of page.changes) {
      const isDelete = item.deleted || item.operation === 'DELETE';
      switch (item.entityType) {
        case 'USER_PROFILE':
          if (isDelete) {
            await txn.runAsync(`DELETE FROM local_user_profiles WHERE owner_sub = ? AND id = ?`, [
              ownerSub,
              item.entityId,
            ]);
          } else if (item.profile) {
            await upsertProfileRow(txn, ownerSub, item.profile, 0);
          }
          break;
        case 'VEHICLE':
          if (isDelete) {
            await txn.runAsync(`DELETE FROM local_vehicles WHERE owner_sub = ? AND id = ?`, [
              ownerSub,
              item.entityId,
            ]);
          } else if (item.vehicle) {
            await upsertVehicleRow(txn, ownerSub, item.vehicle, 0);
          }
          break;
        case 'JOURNEY':
          if (isDelete) {
            await txn.runAsync(`DELETE FROM local_journeys WHERE owner_sub = ? AND id = ?`, [
              ownerSub,
              item.entityId,
            ]);
          } else if (item.journey) {
            await upsertJourneyRow(txn, ownerSub, item.journey, 0);
          }
          break;
        case 'JOURNEY_ROUTE':
          if (isDelete) {
            await txn.runAsync(`DELETE FROM local_journey_routes WHERE owner_sub = ? AND id = ?`, [
              ownerSub,
              item.entityId,
            ]);
          } else if (item.journeyRoute) {
            await upsertJourneyRouteRow(txn, ownerSub, item.journeyRoute, 0);
          }
          break;
        case 'CHARGING_SESSION':
          if (isDelete) {
            await txn.runAsync(`DELETE FROM local_charging_sessions WHERE owner_sub = ? AND id = ?`, [
              ownerSub,
              item.entityId,
            ]);
          } else if (item.chargingSession) {
            await upsertChargingSessionRow(txn, ownerSub, item.chargingSession, 0);
          }
          break;
        case 'BATTERY_RECORD':
          if (isDelete) {
            await txn.runAsync(`DELETE FROM local_battery_records WHERE owner_sub = ? AND id = ?`, [
              ownerSub,
              item.entityId,
            ]);
          } else if (item.batteryRecord) {
            await upsertBatteryRecordRow(txn, ownerSub, item.batteryRecord, 0);
          }
          break;
      }
      appliedCount += 1;
    }

    await txn.runAsync(
      `INSERT INTO sync_meta (owner_sub, sync_cursor, latest_server_cursor, last_pull_at, full_resync_required, full_resync_reason)
       VALUES (?, ?, ?, ?, 0, NULL)
       ON CONFLICT(owner_sub) DO UPDATE SET
         sync_cursor = excluded.sync_cursor,
         latest_server_cursor = excluded.latest_server_cursor,
         last_pull_at = excluded.last_pull_at,
         full_resync_required = 0,
         full_resync_reason = NULL`,
      [ownerSub, page.nextCursor, page.latestCursor, nowIso],
    );

    return { appliedCount, resetTriggered: false };
  });
}

/**
 * Deletes all SQLite user-owned records for an authenticated subject while leaving
 * shared public catalogs (`cached_battery_specs`, `cached_stations`) and anonymous drafts intact.
 */
export async function wipeUserOwnedData(
  db: DatabaseExecutor,
  ownerSub: string,
  includeDrafts: boolean = true,
): Promise<void> {
  await db.withExclusiveTransactionAsync(async (txn) => {
    await txn.runAsync(`DELETE FROM sync_conflicts WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM sync_outbox WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM sync_meta WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM local_battery_records WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM local_charging_sessions WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM local_journey_routes WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM local_journeys WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM local_vehicles WHERE owner_sub = ?`, [ownerSub]);
    await txn.runAsync(`DELETE FROM local_user_profiles WHERE owner_sub = ?`, [ownerSub]);
    if (includeDrafts && ownerSub !== ANONYMOUS_DRAFT_OWNER) {
      await txn.runAsync(`DELETE FROM journey_drafts WHERE owner_sub = ?`, [ownerSub]);
    }
  });
}

/**
 * Removes ALL authenticated user data across any stored `owner_sub`, preserving only public catalogs.
 */
export async function wipeAllAuthenticatedUserData(
  db: DatabaseExecutor,
  preserveAnonymousDrafts: boolean = true,
): Promise<void> {
  await db.withExclusiveTransactionAsync(async (txn) => {
    await txn.runAsync(`DELETE FROM sync_conflicts`);
    await txn.runAsync(`DELETE FROM sync_outbox`);
    await txn.runAsync(`DELETE FROM sync_meta`);
    await txn.runAsync(`DELETE FROM local_battery_records`);
    await txn.runAsync(`DELETE FROM local_charging_sessions`);
    await txn.runAsync(`DELETE FROM local_journey_routes`);
    await txn.runAsync(`DELETE FROM local_journeys`);
    await txn.runAsync(`DELETE FROM local_vehicles`);
    await txn.runAsync(`DELETE FROM local_user_profiles`);
    if (preserveAnonymousDrafts) {
      await txn.runAsync(`DELETE FROM journey_drafts WHERE owner_sub <> ?`, [ANONYMOUS_DRAFT_OWNER]);
    } else {
      await txn.runAsync(`DELETE FROM journey_drafts`);
    }
  });
}
