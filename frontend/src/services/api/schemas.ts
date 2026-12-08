import { z } from 'zod';

// --- Backend Enum Schemas (matched verbatim to Java backend com.evora.backend.entity.enums) ---

export const AvailabilitySourceSchema = z.enum([
  'LIVE_TELEMETRY',
  'CACHED_FEED',
  'COMMUNITY_REPORTED',
  'ESTIMATED',
]);

export const BatteryChemistrySchema = z.enum(['LFP', 'NMC', 'NCA', 'LTO', 'OTHER']);

export const ChargingDataSourceSchema = z.enum([
  'TELEMETRY',
  'CPO_RECEIPT',
  'ESTIMATED',
  'MANUAL',
]);

export const ChargingSessionStatusSchema = z.enum([
  'PLANNED',
  'IN_PROGRESS',
  'COMPLETED',
  'ABORTED',
  'FAILED',
]);

export const ConfidenceLevelSchema = z.enum(['HIGH', 'MEDIUM', 'LOW']);

export const ConnectorAvailabilityStatusSchema = z.enum([
  'AVAILABLE',
  'OCCUPIED',
  'OUT_OF_ORDER',
  'RESERVED',
  'UNKNOWN',
]);

export const ConnectorTypeSchema = z.enum([
  'TYPE_2',
  'CCS2',
  'CHADEMO',
  'GB_T',
  'BHARAT_AC_001',
  'BHARAT_DC_001',
  'IS_17017_2_6',
  'PROPRIETARY_2W',
]);

export const DistanceUnitSchema = z.enum(['KM', 'MI']);
export const DriveLayoutSchema = z.enum(['FWD', 'RWD', 'AWD']);
export const JourneyStatusSchema = z.enum([
  'PLANNED',
  'ACTIVE',
  'PAUSED',
  'COMPLETED',
  'CANCELLED',
  'RECOVERED_OFFLINE',
]);
export const PowerTypeSchema = z.enum(['AC_1_PHASE', 'AC_3_PHASE', 'DC']);
export const RouteSourceSchema = z.enum([
  'ONLINE_PLANNER',
  'OFFLINE_CACHE',
  'AGENTIC_REROUTE',
  'MANUAL',
]);
export const SocSourceSchema = z.enum([
  'TELEMETRY_OBD',
  'TELEMETRY_OEM',
  'ESTIMATED',
  'MANUAL',
]);
export const StationAccessTypeSchema = z.enum([
  'PUBLIC',
  'SEMI_PUBLIC',
  'PRIVATE',
  'RESTRICTED',
]);
export const StationExternalSourceSchema = z.enum([
  'OCPI',
  'OPEN_CHARGE_MAP',
  'CPO_FEED',
  'USER_REPORTED',
]);
export const StationOperationalStatusSchema = z.enum([
  'OPERATIONAL',
  'MAINTENANCE',
  'OFFLINE',
  'PLANNED',
  'UNKNOWN',
]);
export const SyncEntityTypeSchema = z.enum([
  'USER_PROFILE',
  'VEHICLE',
  'JOURNEY',
  'JOURNEY_ROUTE',
  'CHARGING_SESSION',
  'BATTERY_RECORD',
]);
export const SyncOperationSchema = z.enum(['UPSERT', 'DELETE']);
export const TelemetryCapabilitySchema = z.enum([
  'NONE',
  'OBD_BLE',
  'OEM_CLOUD_API',
  'HYBRID',
]);
export const VehicleCategorySchema = z.enum([
  'TWO_WHEELER',
  'THREE_WHEELER',
  'FOUR_WHEELER',
  'COMMERCIAL',
]);
export const VehicleStatusSchema = z.enum(['ACTIVE', 'ARCHIVED']);

// --- Problem Details (RFC 9457) ---

export const ProblemFieldErrorSchema = z.object({
  field: z.string(),
  message: z.string(),
});

export const ProblemDetailSchema = z
  .object({
    type: z.string().optional(),
    title: z.string().optional(),
    status: z.number().optional(),
    detail: z.string().optional(),
    instance: z.string().optional(),
    errors: z.array(ProblemFieldErrorSchema).optional(),
    resourceType: z.string().optional(),
    expectedSyncVersion: z.number().optional(),
    currentSyncVersion: z.number().optional(),
    record: z.record(z.string(), z.unknown()).nullable().optional(),
  })
  .passthrough();

// --- Public Health & Catalog Schemas ---

export const HealthResponseSchema = z.object({
  status: z.string(),
  application: z.string(),
});
export type HealthResponse = z.infer<typeof HealthResponseSchema>;

export const BatterySpecSourceResponseSchema = z.object({
  url: z.string(),
  title: z.string(),
  publisher: z.string(),
  publishedOn: z.string().nullable().optional(),
  verifiedOn: z.string(),
  fieldsCovered: z.array(z.string()),
  evidenceNote: z.string().nullable().optional(),
});

export const BatterySpecResponseSchema = z.object({
  id: z.string().uuid(),
  make: z.string(),
  model: z.string(),
  generation: z.string().nullable().optional(),
  variant: z.string().nullable().optional(),
  variantNames: z.string().nullable().optional(),
  modelYear: z.number().nullable().optional(),
  launchedOn: z.string().nullable().optional(),
  vehicleCategory: VehicleCategorySchema,
  driveLayout: DriveLayoutSchema.nullable().optional(),
  nominalCapacityKwh: z.number(),
  usableCapacityKwh: z.number().nullable().optional(),
  ratedRangeKm: z.number().nullable().optional(),
  rangeTestCycle: z.string().nullable().optional(),
  baselineEfficiencyWhPerKm: z.number().nullable().optional(),
  maxAcChargeKw: z.number().nullable().optional(),
  maxDcChargeKw: z.number().nullable().optional(),
  primaryConnectorType: ConnectorTypeSchema.nullable().optional(),
  secondaryConnectorType: ConnectorTypeSchema.nullable().optional(),
  batteryChemistry: BatteryChemistrySchema.nullable().optional(),
  nominalVoltageV: z.number().nullable().optional(),
  verifiedCatalog: z.boolean(),
  sources: z.array(BatterySpecSourceResponseSchema),
});
export type BatterySpecResponse = z.infer<typeof BatterySpecResponseSchema>;

export const ConnectorResponseSchema = z.object({
  id: z.string().uuid(),
  connectorCode: z.string(),
  connectorType: ConnectorTypeSchema,
  powerType: PowerTypeSchema,
  maxPowerKw: z.number(),
  maxVoltageV: z.number().nullable().optional(),
  maxAmperageA: z.number().nullable().optional(),
  tariffPerKwhInr: z.number().nullable().optional(),
  availabilityStatus: ConnectorAvailabilityStatusSchema,
  statusSource: AvailabilitySourceSchema,
  lastStatusSyncedAt: z.string().nullable().optional(),
});
export type ConnectorResponse = z.infer<typeof ConnectorResponseSchema>;

export const StationResponseSchema = z.object({
  id: z.string().uuid(),
  name: z.string(),
  operatorName: z.string().nullable().optional(),
  latitude: z.number(),
  longitude: z.number(),
  addressLine: z.string().nullable().optional(),
  city: z.string().nullable().optional(),
  state: z.string().nullable().optional(),
  postalCode: z.string().nullable().optional(),
  countryCode: z.string(),
  accessType: StationAccessTypeSchema,
  operationalStatus: StationOperationalStatusSchema,
  open24x7: z.boolean().nullable().optional(),
  availabilitySource: AvailabilitySourceSchema,
  lastStatusSyncedAt: z.string().nullable().optional(),
  externalSource: StationExternalSourceSchema.nullable().optional(),
  connectors: z.array(ConnectorResponseSchema),
  updatedAt: z.string(),
});
export type StationResponse = z.infer<typeof StationResponseSchema>;

export const StationSearchResponseSchema = z.object({
  stations: z.array(StationResponseSchema),
  truncated: z.boolean(),
});
export type StationSearchResponse = z.infer<typeof StationSearchResponseSchema>;

// --- Waypoint Schema v1 (strictly aligned with backend WaypointValidator.java) ---

export const WaypointTypeSchema = z.enum([
  'ORIGIN',
  'CHARGING_STOP',
  'WAYPOINT',
  'DESTINATION',
]);

export const WaypointV1ItemSchema = z.object({
  sequence: z.number().int().min(0),
  type: WaypointTypeSchema,
  latitude: z.number().min(-90).max(90),
  longitude: z.number().min(-180).max(180),
  name: z.string().trim().min(1).max(180).nullable().optional(),
  stationId: z.string().uuid().nullable().optional(),
  socPct: z.number().min(0).max(100).nullable().optional(),
  chargeDurationMinutes: z.number().int().min(0).max(1440).nullable().optional(),
});

export const WaypointsSummaryV1Schema = z
  .object({
    schemaVersion: z.literal(1),
    waypoints: z.array(WaypointV1ItemSchema).min(2).max(100),
  })
  .superRefine((val, ctx) => {
    let prevSeq = -1;
    val.waypoints.forEach((wp, index) => {
      if (wp.sequence <= prevSeq) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: 'sequence must be strictly increasing from 0',
          path: ['waypoints', index, 'sequence'],
        });
      }
      prevSeq = wp.sequence;

      if (index === 0 && wp.type !== 'ORIGIN') {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: 'first waypoint must have type ORIGIN',
          path: ['waypoints', index, 'type'],
        });
      } else if (index === val.waypoints.length - 1 && wp.type !== 'DESTINATION') {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: 'last waypoint must have type DESTINATION',
          path: ['waypoints', index, 'type'],
        });
      } else if (
        index > 0 &&
        index < val.waypoints.length - 1 &&
        (wp.type === 'ORIGIN' || wp.type === 'DESTINATION')
      ) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          message: 'ORIGIN must be first and DESTINATION must be last',
          path: ['waypoints', index, 'type'],
        });
      }
    });
    const encoded = JSON.stringify(val);
    if (encoded.length > 65536) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        message: 'waypointsSummary must be at most 64 KiB',
        path: ['waypoints'],
      });
    }
  });
export type WaypointsSummaryV1 = z.infer<typeof WaypointsSummaryV1Schema>;

// --- Authenticated User Domain Schemas ---

export const ProfileResponseSchema = z.object({
  id: z.string().uuid(),
  displayName: z.string().nullable().optional(),
  preferredDistanceUnit: DistanceUnitSchema,
  preferredCurrency: z.string(),
  timezone: z.string(),
  syncVersion: z.number().int(),
  changeSeq: z.number().int(),
  clientUpdatedAt: z.string().nullable().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type ProfileResponse = z.infer<typeof ProfileResponseSchema>;

export const AccountDeletionResponseSchema = z.object({
  evoraDataDeleted: z.boolean(),
  deletedAt: z.string(),
  identityAccountDeleted: z.boolean(),
  identityAccountAction: z.string(),
});
export type AccountDeletionResponse = z.infer<typeof AccountDeletionResponseSchema>;

export const VehicleResponseSchema = z.object({
  id: z.string().uuid(),
  batterySpecId: z.string().uuid(),
  nickname: z.string(),
  registrationNumber: z.string().nullable().optional(),
  vin: z.string().nullable().optional(),
  telemetryCapability: TelemetryCapabilitySchema,
  telemetryProvider: z.string().nullable().optional(),
  minReserveSocPct: z.number(),
  targetChargeSocPct: z.number(),
  defaultVehicle: z.boolean(),
  vehicleStatus: VehicleStatusSchema,
  syncVersion: z.number().int(),
  changeSeq: z.number().int(),
  clientUpdatedAt: z.string().nullable().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type VehicleResponse = z.infer<typeof VehicleResponseSchema>;

export const JourneyResponseSchema = z.object({
  id: z.string().uuid(),
  vehicleId: z.string().uuid(),
  title: z.string().nullable().optional(),
  originName: z.string(),
  originLatitude: z.number(),
  originLongitude: z.number(),
  destinationName: z.string(),
  destinationLatitude: z.number(),
  destinationLongitude: z.number(),
  initialSocPct: z.number(),
  initialSocSource: SocSourceSchema,
  targetArrivalSocPct: z.number(),
  vehicleMinReserveSocPct: z.number(),
  targetBelowReserveWarning: z.boolean(),
  plannedDepartureAt: z.string().nullable().optional(),
  actualStartedAt: z.string().nullable().optional(),
  actualCompletedAt: z.string().nullable().optional(),
  journeyStatus: JourneyStatusSchema,
  offlineCreated: z.boolean(),
  syncVersion: z.number().int(),
  changeSeq: z.number().int(),
  clientUpdatedAt: z.string().nullable().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type JourneyResponse = z.infer<typeof JourneyResponseSchema>;

export const JourneyRouteResponseSchema = z.object({
  id: z.string().uuid(),
  journeyId: z.string().uuid(),
  routeVersion: z.number().int(),
  routeSource: RouteSourceSchema,
  totalDistanceKm: z.number(),
  estimatedDurationMinutes: z.number().int(),
  estimatedEnergyKwh: z.number(),
  estimatedArrivalSocPct: z.number(),
  predictedChargingStops: z.number().int(),
  encodedPolyline: z.string().nullable().optional(),
  waypointsSummary: WaypointsSummaryV1Schema.nullable().optional(),
  confidenceLevel: ConfidenceLevelSchema,
  selected: z.boolean(),
  syncVersion: z.number().int(),
  changeSeq: z.number().int(),
  clientUpdatedAt: z.string().nullable().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type JourneyRouteResponse = z.infer<typeof JourneyRouteResponseSchema>;

export const ChargingSessionResponseSchema = z.object({
  id: z.string().uuid(),
  vehicleId: z.string().uuid(),
  journeyId: z.string().uuid().nullable().optional(),
  stationId: z.string().uuid().nullable().optional(),
  connectorId: z.string().uuid().nullable().optional(),
  adHocLocationName: z.string().nullable().optional(),
  sessionStatus: ChargingSessionStatusSchema,
  dataSource: ChargingDataSourceSchema,
  startedAt: z.string().nullable().optional(),
  endedAt: z.string().nullable().optional(),
  startSocPct: z.number().nullable().optional(),
  endSocPct: z.number().nullable().optional(),
  energyDeliveredKwh: z.number().nullable().optional(),
  peakPowerKw: z.number().nullable().optional(),
  totalCostInr: z.number().nullable().optional(),
  syncVersion: z.number().int(),
  changeSeq: z.number().int(),
  clientUpdatedAt: z.string().nullable().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});
export type ChargingSessionResponse = z.infer<typeof ChargingSessionResponseSchema>;

export const BatteryRecordResponseSchema = z.object({
  id: z.string().uuid(),
  vehicleId: z.string().uuid(),
  journeyId: z.string().uuid().nullable().optional(),
  journeyRouteId: z.string().uuid().nullable().optional(),
  recordedAt: z.string(),
  dataSource: SocSourceSchema,
  socPct: z.number(),
  sohPct: z.number().nullable().optional(),
  estimatedRemainingRangeKm: z.number().nullable().optional(),
  odometerKm: z.number().nullable().optional(),
  distanceDeltaKm: z.number().nullable().optional(),
  energyConsumedKwh: z.number().nullable().optional(),
  avgConsumptionWhPerKm: z.number().nullable().optional(),
  batteryTempCelsius: z.number().nullable().optional(),
  ambientTempCelsius: z.number().nullable().optional(),
  latitude: z.number().nullable().optional(),
  longitude: z.number().nullable().optional(),
  changeSeq: z.number().int(),
  clientUpdatedAt: z.string().nullable().optional(),
  createdAt: z.string(),
});
export type BatteryRecordResponse = z.infer<typeof BatteryRecordResponseSchema>;

export const BatteryRecordBatchResponseSchema = z.object({
  records: z.array(BatteryRecordResponseSchema),
  created: z.number().int(),
});
export type BatteryRecordBatchResponse = z.infer<typeof BatteryRecordBatchResponseSchema>;

export const BatteryRecordPageResponseSchema = z.object({
  records: z.array(BatteryRecordResponseSchema),
  truncated: z.boolean(),
});
export type BatteryRecordPageResponse = z.infer<typeof BatteryRecordPageResponseSchema>;

export const SyncChangeItemResponseSchema = z.object({
  changeSeq: z.number().int(),
  entityType: SyncEntityTypeSchema,
  entityId: z.string().uuid(),
  parentId: z.string().uuid().nullable().optional(),
  operation: SyncOperationSchema,
  syncVersion: z.number().int(),
  deleted: z.boolean(),
  deletedAt: z.string().nullable().optional(),
  occurredAt: z.string(),
  profile: ProfileResponseSchema.nullable().optional(),
  vehicle: VehicleResponseSchema.nullable().optional(),
  journey: JourneyResponseSchema.nullable().optional(),
  journeyRoute: JourneyRouteResponseSchema.nullable().optional(),
  chargingSession: ChargingSessionResponseSchema.nullable().optional(),
  batteryRecord: BatteryRecordResponseSchema.nullable().optional(),
});
export type SyncChangeItemResponse = z.infer<typeof SyncChangeItemResponseSchema>;

export const SyncChangesResponseSchema = z.object({
  requestedCursor: z.number().int(),
  nextCursor: z.number().int(),
  latestCursor: z.number().int(),
  minAvailableCursor: z.number().int(),
  hasMore: z.boolean(),
  fullResyncRequired: z.boolean(),
  fullResyncReason: z.string().nullable().optional(),
  changes: z.array(SyncChangeItemResponseSchema),
});
export type SyncChangesResponse = z.infer<typeof SyncChangesResponseSchema>;
