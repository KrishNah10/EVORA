import type {
  BatterySpecResponse,
  ConnectorResponse,
  StationResponse,
} from '../../../services/api/schemas';
import type { DatabaseExecutor, FreshnessTier } from '../types';

export interface CachedBatterySpecRecord {
  spec: BatterySpecResponse;
  lastSyncedAt: string;
  freshnessTier: FreshnessTier;
}

export interface CachedStationRecord {
  station: StationResponse;
  lastSyncedAt: string;
  catalogFreshnessTier: FreshnessTier;
  availabilityFreshnessTier: FreshnessTier;
}

export function computeFreshnessTier(
  isoTimestamp: string | null | undefined,
  nowMs: number = Date.now(),
): FreshnessTier {
  if (!isoTimestamp) return 'unknown';
  const ts = Date.parse(isoTimestamp);
  if (Number.isNaN(ts)) return 'unknown';
  const ageMs = Math.max(0, nowMs - ts);
  if (ageMs < 5 * 60_000) return 'fresh';
  if (ageMs < 60 * 60_000) return 'recent';
  return 'stale';
}

export async function upsertBatterySpecsCatalog(
  db: DatabaseExecutor,
  specs: BatterySpecResponse[],
  nowIso: string = new Date().toISOString(),
): Promise<void> {
  if (specs.length === 0) return;
  await db.withExclusiveTransactionAsync(async (txn) => {
    for (const s of specs) {
      await txn.runAsync(
        `INSERT INTO cached_battery_specs (
          id, make, model, generation, variant, variant_names, model_year,
          vehicle_category, nominal_capacity_kwh, usable_capacity_kwh, rated_range_km,
          range_test_cycle, baseline_efficiency_wh_per_km, max_ac_charge_kw, max_dc_charge_kw,
          primary_connector_type, secondary_connector_type, battery_chemistry, nominal_voltage_v,
          verified_catalog, sources_json, last_synced_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          make = excluded.make,
          model = excluded.model,
          generation = excluded.generation,
          variant = excluded.variant,
          variant_names = excluded.variant_names,
          model_year = excluded.model_year,
          vehicle_category = excluded.vehicle_category,
          nominal_capacity_kwh = excluded.nominal_capacity_kwh,
          usable_capacity_kwh = excluded.usable_capacity_kwh,
          rated_range_km = excluded.rated_range_km,
          range_test_cycle = excluded.range_test_cycle,
          baseline_efficiency_wh_per_km = excluded.baseline_efficiency_wh_per_km,
          max_ac_charge_kw = excluded.max_ac_charge_kw,
          max_dc_charge_kw = excluded.max_dc_charge_kw,
          primary_connector_type = excluded.primary_connector_type,
          secondary_connector_type = excluded.secondary_connector_type,
          battery_chemistry = excluded.battery_chemistry,
          nominal_voltage_v = excluded.nominal_voltage_v,
          verified_catalog = excluded.verified_catalog,
          sources_json = excluded.sources_json,
          last_synced_at = excluded.last_synced_at`,
        [
          s.id,
          s.make,
          s.model,
          s.generation ?? null,
          s.variant ?? null,
          s.variantNames ?? null,
          s.modelYear ?? null,
          s.vehicleCategory,
          s.nominalCapacityKwh,
          s.usableCapacityKwh ?? null,
          s.ratedRangeKm ?? null,
          s.rangeTestCycle ?? null,
          s.baselineEfficiencyWhPerKm ?? null,
          s.maxAcChargeKw ?? null,
          s.maxDcChargeKw ?? null,
          s.primaryConnectorType ?? null,
          s.secondaryConnectorType ?? null,
          s.batteryChemistry ?? null,
          s.nominalVoltageV ?? null,
          s.verifiedCatalog ? 1 : 0,
          JSON.stringify(s.sources),
          nowIso,
        ],
      );
    }
  });
}

export async function listCachedBatterySpecs(
  db: DatabaseExecutor,
  categoryFilter?: string,
  nowMs: number = Date.now(),
): Promise<CachedBatterySpecRecord[]> {
  const rows = categoryFilter
    ? await db.getAllAsync<Record<string, unknown>>(
        `SELECT * FROM cached_battery_specs WHERE vehicle_category = ? ORDER BY make ASC, model ASC`,
        [categoryFilter],
      )
    : await db.getAllAsync<Record<string, unknown>>(
        `SELECT * FROM cached_battery_specs ORDER BY make ASC, model ASC`,
      );

  return rows.map((r) => ({
    spec: {
      id: String(r.id),
      make: String(r.make),
      model: String(r.model),
      generation: (r.generation as string | null) ?? null,
      variant: (r.variant as string | null) ?? null,
      variantNames: (r.variant_names as string | null) ?? null,
      modelYear: (r.model_year as number | null) ?? null,
      launchedOn: null,
      vehicleCategory: r.vehicle_category as BatterySpecResponse['vehicleCategory'],
      driveLayout: null,
      nominalCapacityKwh: Number(r.nominal_capacity_kwh),
      usableCapacityKwh: r.usable_capacity_kwh !== null ? Number(r.usable_capacity_kwh) : null,
      ratedRangeKm: r.rated_range_km !== null ? Number(r.rated_range_km) : null,
      rangeTestCycle: (r.range_test_cycle as string | null) ?? null,
      baselineEfficiencyWhPerKm:
        r.baseline_efficiency_wh_per_km !== null
          ? Number(r.baseline_efficiency_wh_per_km)
          : null,
      maxAcChargeKw: r.max_ac_charge_kw !== null ? Number(r.max_ac_charge_kw) : null,
      maxDcChargeKw: r.max_dc_charge_kw !== null ? Number(r.max_dc_charge_kw) : null,
      primaryConnectorType:
        (r.primary_connector_type as BatterySpecResponse['primaryConnectorType']) ?? null,
      secondaryConnectorType:
        (r.secondary_connector_type as BatterySpecResponse['secondaryConnectorType']) ?? null,
      batteryChemistry:
        (r.battery_chemistry as BatterySpecResponse['batteryChemistry']) ?? null,
      nominalVoltageV: r.nominal_voltage_v !== null ? Number(r.nominal_voltage_v) : null,
      verifiedCatalog: Number(r.verified_catalog) === 1,
      sources: JSON.parse(String(r.sources_json)) as BatterySpecResponse['sources'],
    },
    lastSyncedAt: String(r.last_synced_at),
    freshnessTier: computeFreshnessTier(String(r.last_synced_at), nowMs),
  }));
}

export async function upsertStationsCatalog(
  db: DatabaseExecutor,
  stations: StationResponse[],
  nowIso: string = new Date().toISOString(),
): Promise<void> {
  if (stations.length === 0) return;
  await db.withExclusiveTransactionAsync(async (txn) => {
    for (const s of stations) {
      await txn.runAsync(
        `INSERT INTO cached_stations (
          id, name, operator_name, latitude, longitude, address_line, city, state,
          postal_code, country_code, access_type, operational_status, open_24x7,
          availability_source, last_status_synced_at, external_source, connectors_json,
          updated_at, last_synced_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(id) DO UPDATE SET
          name = excluded.name,
          operator_name = excluded.operator_name,
          latitude = excluded.latitude,
          longitude = excluded.longitude,
          address_line = excluded.address_line,
          city = excluded.city,
          state = excluded.state,
          postal_code = excluded.postal_code,
          country_code = excluded.country_code,
          access_type = excluded.access_type,
          operational_status = excluded.operational_status,
          open_24x7 = excluded.open_24x7,
          availability_source = excluded.availability_source,
          last_status_synced_at = excluded.last_status_synced_at,
          external_source = excluded.external_source,
          connectors_json = excluded.connectors_json,
          updated_at = excluded.updated_at,
          last_synced_at = excluded.last_synced_at`,
        [
          s.id,
          s.name,
          s.operatorName ?? null,
          s.latitude,
          s.longitude,
          s.addressLine ?? null,
          s.city ?? null,
          s.state ?? null,
          s.postalCode ?? null,
          s.countryCode,
          s.accessType,
          s.operationalStatus,
          s.open24x7 === null || s.open24x7 === undefined ? null : s.open24x7 ? 1 : 0,
          s.availabilitySource,
          s.lastStatusSyncedAt ?? null,
          s.externalSource ?? null,
          JSON.stringify(s.connectors),
          s.updatedAt,
          nowIso,
        ],
      );
    }
  });
}

function mapStationRow(r: Record<string, unknown>, nowMs: number): CachedStationRecord {
  const lastStatusSyncedAt = (r.last_status_synced_at as string | null) ?? null;
  const lastSyncedAt = String(r.last_synced_at);
  return {
    station: {
      id: String(r.id),
      name: String(r.name),
      operatorName: (r.operator_name as string | null) ?? null,
      latitude: Number(r.latitude),
      longitude: Number(r.longitude),
      addressLine: (r.address_line as string | null) ?? null,
      city: (r.city as string | null) ?? null,
      state: (r.state as string | null) ?? null,
      postalCode: (r.postal_code as string | null) ?? null,
      countryCode: String(r.country_code),
      accessType: r.access_type as StationResponse['accessType'],
      operationalStatus: r.operational_status as StationResponse['operationalStatus'],
      open24x7: r.open_24x7 === null ? null : Number(r.open_24x7) === 1,
      availabilitySource: r.availability_source as StationResponse['availabilitySource'],
      lastStatusSyncedAt,
      externalSource: (r.external_source as StationResponse['externalSource']) ?? null,
      connectors: JSON.parse(String(r.connectors_json)) as ConnectorResponse[],
      updatedAt: String(r.updated_at),
    },
    lastSyncedAt,
    catalogFreshnessTier: computeFreshnessTier(lastSyncedAt, nowMs),
    availabilityFreshnessTier: computeFreshnessTier(lastStatusSyncedAt, nowMs),
  };
}

export async function listCachedStations(
  db: DatabaseExecutor,
  filters?: { connectorType?: string | null; minPowerKw?: number | null },
  nowMs: number = Date.now(),
): Promise<CachedStationRecord[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM cached_stations ORDER BY name ASC`,
  );
  return rows
    .map((r) => mapStationRow(r, nowMs))
    .filter((item) => {
      if (!filters?.connectorType && !filters?.minPowerKw) return true;
      return item.station.connectors.some((c) => {
        if (filters.connectorType && c.connectorType !== filters.connectorType) return false;
        if (filters.minPowerKw && c.maxPowerKw < filters.minPowerKw) return false;
        return true;
      });
    });
}

export async function getCachedStationById(
  db: DatabaseExecutor,
  stationId: string,
  nowMs: number = Date.now(),
): Promise<CachedStationRecord | null> {
  const row = await db.getFirstAsync<Record<string, unknown>>(
    `SELECT * FROM cached_stations WHERE id = ?`,
    [stationId],
  );
  return row ? mapStationRow(row, nowMs) : null;
}
