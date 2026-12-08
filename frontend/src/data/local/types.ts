export type SqlBindValue = string | number | null;

export interface SqlRunResult {
  changes: number;
  lastInsertRowId: number;
}

/**
 * Minimal async SQLite abstraction satisfied by both Expo SQLite (`SQLiteDatabase`)
 * and real embedded SQLite (`node:sqlite`) in Jest tests.
 */
export interface DatabaseExecutor {
  execAsync(sql: string): Promise<void>;
  runAsync(sql: string, params?: SqlBindValue[]): Promise<SqlRunResult>;
  getFirstAsync<T>(sql: string, params?: SqlBindValue[]): Promise<T | null>;
  getAllAsync<T>(sql: string, params?: SqlBindValue[]): Promise<T[]>;
  withExclusiveTransactionAsync<T>(fn: (txn: DatabaseExecutor) => Promise<T>): Promise<T>;
  closeAsync(): Promise<void>;
}

export const ANONYMOUS_DRAFT_OWNER = 'ANONYMOUS_DRAFT';

export type FreshnessTier = 'fresh' | 'recent' | 'stale' | 'unknown';

export type OutboxOperation =
  | 'VEHICLE_CREATE'
  | 'VEHICLE_PATCH'
  | 'VEHICLE_DELETE'
  | 'PROFILE_PATCH'
  | 'JOURNEY_CREATE'
  | 'JOURNEY_PATCH'
  | 'JOURNEY_DELETE'
  | 'JOURNEY_ROUTE_CREATE'
  | 'JOURNEY_ROUTE_SELECT'
  | 'CHARGING_SESSION_CREATE'
  | 'CHARGING_SESSION_PATCH'
  | 'CHARGING_SESSION_DELETE'
  | 'BATTERY_RECORDS_CREATE';

export type OutboxStatus =
  | 'PENDING'
  | 'IN_FLIGHT'
  | 'FAILED_CONFLICT'
  | 'FAILED_PERMANENT'
  | 'CANCELLED';

export interface LocalJourneyDraft {
  draftId: string;
  ownerSub: string;
  title: string | null;
  vehicleId: string | null;
  specId: string | null;
  originName: string;
  originLatitude: number;
  originLongitude: number;
  destinationName: string;
  destinationLatitude: number;
  destinationLongitude: number;
  initialSocPct: number;
  targetArrivalSocPct: number;
  waypointsSummaryJson: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface SyncOutboxRow {
  outboxId: string;
  ownerSub: string;
  entityType: string;
  entityId: string;
  operation: OutboxOperation;
  method: 'POST' | 'PATCH' | 'DELETE';
  path: string;
  frozenPayloadJson: string | null;
  expectedSyncVersion: number | null;
  idempotentCreateId: string | null;
  retryCount: number;
  nextRetryAtMs: number;
  status: OutboxStatus;
  lastError: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface SyncMetaRow {
  ownerSub: string;
  syncCursor: number;
  latestServerCursor: number;
  lastPullAt: string | null;
  fullResyncRequired: boolean;
  fullResyncReason: string | null;
}

export interface SyncConflictRow {
  conflictId: string;
  ownerSub: string;
  outboxId: string | null;
  entityType: string;
  entityId: string;
  expectedSyncVersion: number;
  currentSyncVersion: number;
  localPayloadJson: string;
  serverRecordJson: string | null;
  resolutionStatus: 'OPEN' | 'ACCEPTED_SERVER' | 'OVERWROTE_WITH_LOCAL';
  createdAt: string;
  resolvedAt: string | null;
}
