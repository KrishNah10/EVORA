export const SCHEMA_VERSION_1 = 1;

export const V1_INITIAL_SQL = `
CREATE TABLE IF NOT EXISTS cached_battery_specs (
  id TEXT PRIMARY KEY NOT NULL,
  make TEXT NOT NULL,
  model TEXT NOT NULL,
  generation TEXT,
  variant TEXT,
  variant_names TEXT,
  model_year INTEGER,
  vehicle_category TEXT NOT NULL,
  nominal_capacity_kwh REAL NOT NULL,
  usable_capacity_kwh REAL,
  rated_range_km REAL,
  range_test_cycle TEXT,
  baseline_efficiency_wh_per_km REAL,
  max_ac_charge_kw REAL,
  max_dc_charge_kw REAL,
  primary_connector_type TEXT,
  secondary_connector_type TEXT,
  battery_chemistry TEXT,
  nominal_voltage_v REAL,
  verified_catalog INTEGER NOT NULL DEFAULT 1,
  sources_json TEXT NOT NULL,
  last_synced_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS cached_stations (
  id TEXT PRIMARY KEY NOT NULL,
  name TEXT NOT NULL,
  operator_name TEXT,
  latitude REAL NOT NULL,
  longitude REAL NOT NULL,
  address_line TEXT,
  city TEXT,
  state TEXT,
  postal_code TEXT,
  country_code TEXT NOT NULL,
  access_type TEXT NOT NULL,
  operational_status TEXT NOT NULL,
  open_24x7 INTEGER,
  availability_source TEXT NOT NULL,
  last_status_synced_at TEXT,
  external_source TEXT,
  connectors_json TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  last_synced_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS local_user_profiles (
  owner_sub TEXT PRIMARY KEY NOT NULL,
  id TEXT NOT NULL,
  display_name TEXT,
  preferred_distance_unit TEXT NOT NULL,
  preferred_currency TEXT NOT NULL,
  timezone TEXT NOT NULL,
  sync_version INTEGER NOT NULL,
  change_seq INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 0,
  client_updated_at TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT
);

CREATE TABLE IF NOT EXISTS local_vehicles (
  owner_sub TEXT NOT NULL,
  id TEXT NOT NULL,
  battery_spec_id TEXT NOT NULL,
  nickname TEXT NOT NULL,
  registration_number TEXT,
  vin TEXT,
  telemetry_capability TEXT NOT NULL,
  telemetry_provider TEXT,
  min_reserve_soc_pct REAL NOT NULL,
  target_charge_soc_pct REAL NOT NULL,
  default_vehicle INTEGER NOT NULL,
  vehicle_status TEXT NOT NULL,
  sync_version INTEGER NOT NULL,
  change_seq INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 0,
  client_updated_at TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  PRIMARY KEY (owner_sub, id)
);

CREATE TABLE IF NOT EXISTS local_journeys (
  owner_sub TEXT NOT NULL,
  id TEXT NOT NULL,
  vehicle_id TEXT NOT NULL,
  title TEXT,
  origin_name TEXT NOT NULL,
  origin_latitude REAL NOT NULL,
  origin_longitude REAL NOT NULL,
  destination_name TEXT NOT NULL,
  destination_latitude REAL NOT NULL,
  destination_longitude REAL NOT NULL,
  initial_soc_pct REAL NOT NULL,
  initial_soc_source TEXT NOT NULL,
  target_arrival_soc_pct REAL NOT NULL,
  vehicle_min_reserve_soc_pct REAL NOT NULL,
  target_below_reserve_warning INTEGER NOT NULL DEFAULT 0,
  planned_departure_at TEXT,
  actual_started_at TEXT,
  actual_completed_at TEXT,
  journey_status TEXT NOT NULL,
  offline_created INTEGER NOT NULL DEFAULT 0,
  sync_version INTEGER NOT NULL,
  change_seq INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 0,
  client_updated_at TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  PRIMARY KEY (owner_sub, id),
  FOREIGN KEY (owner_sub, vehicle_id) REFERENCES local_vehicles(owner_sub, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS local_journey_routes (
  owner_sub TEXT NOT NULL,
  id TEXT NOT NULL,
  journey_id TEXT NOT NULL,
  route_version INTEGER NOT NULL,
  route_source TEXT NOT NULL,
  total_distance_km REAL NOT NULL,
  estimated_duration_minutes INTEGER NOT NULL,
  estimated_energy_kwh REAL NOT NULL,
  estimated_arrival_soc_pct REAL NOT NULL,
  predicted_charging_stops INTEGER NOT NULL,
  encoded_polyline TEXT,
  waypoints_summary_json TEXT,
  confidence_level TEXT NOT NULL,
  selected INTEGER NOT NULL DEFAULT 0,
  sync_version INTEGER NOT NULL,
  change_seq INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 0,
  client_updated_at TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  PRIMARY KEY (owner_sub, id),
  FOREIGN KEY (owner_sub, journey_id) REFERENCES local_journeys(owner_sub, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS local_charging_sessions (
  owner_sub TEXT NOT NULL,
  id TEXT NOT NULL,
  vehicle_id TEXT NOT NULL,
  journey_id TEXT,
  station_id TEXT,
  connector_id TEXT,
  ad_hoc_location_name TEXT,
  session_status TEXT NOT NULL,
  data_source TEXT NOT NULL,
  started_at TEXT,
  ended_at TEXT,
  start_soc_pct REAL,
  end_soc_pct REAL,
  energy_delivered_kwh REAL,
  peak_power_kw REAL,
  total_cost_inr REAL,
  sync_version INTEGER NOT NULL,
  change_seq INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 0,
  client_updated_at TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  PRIMARY KEY (owner_sub, id),
  FOREIGN KEY (owner_sub, vehicle_id) REFERENCES local_vehicles(owner_sub, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS local_battery_records (
  owner_sub TEXT NOT NULL,
  id TEXT NOT NULL,
  vehicle_id TEXT NOT NULL,
  journey_id TEXT,
  journey_route_id TEXT,
  recorded_at TEXT NOT NULL,
  data_source TEXT NOT NULL,
  soc_pct REAL NOT NULL,
  soh_pct REAL,
  estimated_remaining_range_km REAL,
  odometer_km REAL,
  distance_delta_km REAL,
  energy_consumed_kwh REAL,
  avg_consumption_wh_per_km REAL,
  battery_temp_celsius REAL,
  ambient_temp_celsius REAL,
  latitude REAL,
  longitude REAL,
  change_seq INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 0,
  client_updated_at TEXT,
  created_at TEXT NOT NULL,
  PRIMARY KEY (owner_sub, id),
  FOREIGN KEY (owner_sub, vehicle_id) REFERENCES local_vehicles(owner_sub, id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS journey_drafts (
  draft_id TEXT PRIMARY KEY NOT NULL,
  owner_sub TEXT NOT NULL,
  title TEXT,
  vehicle_id TEXT,
  spec_id TEXT,
  origin_name TEXT NOT NULL,
  origin_latitude REAL NOT NULL,
  origin_longitude REAL NOT NULL,
  destination_name TEXT NOT NULL,
  destination_latitude REAL NOT NULL,
  destination_longitude REAL NOT NULL,
  initial_soc_pct REAL NOT NULL,
  target_arrival_soc_pct REAL NOT NULL,
  waypoints_summary_json TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sync_outbox (
  outbox_id TEXT PRIMARY KEY NOT NULL,
  owner_sub TEXT NOT NULL,
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  operation TEXT NOT NULL,
  method TEXT NOT NULL,
  path TEXT NOT NULL,
  frozen_payload_json TEXT,
  expected_sync_version INTEGER,
  idempotent_create_id TEXT,
  retry_count INTEGER NOT NULL DEFAULT 0,
  next_retry_at_ms INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL DEFAULT 'PENDING',
  last_error TEXT,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_sync_outbox_owner_status_retry
  ON sync_outbox (owner_sub, status, next_retry_at_ms, created_at);

CREATE TABLE IF NOT EXISTS sync_meta (
  owner_sub TEXT PRIMARY KEY NOT NULL,
  sync_cursor INTEGER NOT NULL DEFAULT 0,
  latest_server_cursor INTEGER NOT NULL DEFAULT 0,
  last_pull_at TEXT,
  full_resync_required INTEGER NOT NULL DEFAULT 0,
  full_resync_reason TEXT
);

CREATE TABLE IF NOT EXISTS sync_conflicts (
  conflict_id TEXT PRIMARY KEY NOT NULL,
  owner_sub TEXT NOT NULL,
  outbox_id TEXT,
  entity_type TEXT NOT NULL,
  entity_id TEXT NOT NULL,
  expected_sync_version INTEGER NOT NULL,
  current_sync_version INTEGER NOT NULL,
  local_payload_json TEXT NOT NULL,
  server_record_json TEXT,
  resolution_status TEXT NOT NULL DEFAULT 'OPEN',
  created_at TEXT NOT NULL,
  resolved_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_sync_conflicts_owner_status
  ON sync_conflicts (owner_sub, resolution_status, created_at);
`;
