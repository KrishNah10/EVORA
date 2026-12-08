import {
  ANONYMOUS_DRAFT_OWNER,
  applySyncChangesPageAtomic,
  completeOutboxItem,
  countPendingOutboxItems,
  deleteJourneyDraft,
  enqueueOutboxMutation,
  generateUuidV4,
  getJourneyDraft,
  getSyncMeta,
  listOpenSyncConflicts,
  listRunnableOutboxItems,
  markOutboxFailedPermanent,
  markOutboxInFlight,
  recordOutboxConflict,
  recoverInFlightOutboxItems,
  rescheduleOutboxRetry,
  resolveConflictRow,
  upsertBatteryRecordRow,
  upsertChargingSessionRow,
  upsertJourneyRouteRow,
  upsertJourneyRow,
  upsertProfileRow,
  upsertVehicleRow,
  wipeUserOwnedData,
  type DatabaseExecutor,
  type OutboxOperation,
  type SyncConflictRow,
  type SyncOutboxRow,
} from '../../data/local';
import { isEvoraApiError } from '../api/errors';
import { evoraApi } from '../api/evoraApi';
import { APP_CONSTANTS } from '../api/config';
import {
  WaypointsSummaryV1Schema,
  type ChargingSessionResponse,
  type JourneyResponse,
  type JourneyRouteResponse,
  type ProfileResponse,
  type VehicleResponse,
  type WaypointsSummaryV1,
} from '../api/schemas';

export interface SyncRunSummary {
  flushedCount: number;
  failedPermanentCount: number;
  conflictCount: number;
  pulledChangeCount: number;
  latestCursor: number;
  fullResyncTriggered: boolean;
  stoppedReason: 'completed' | 'offline' | 'unauthorized' | 'account_deleted' | 'error';
  lastError?: string;
}

// Track single-flight per ownerSub to avoid overlapping flush/pull execution
const activeSyncLocks = new Map<string, Promise<SyncRunSummary>>();

async function markEntitySyncedState(
  db: DatabaseExecutor,
  ownerSub: string,
  row: SyncOutboxRow,
  serverEntity: unknown,
): Promise<void> {
  await db.withExclusiveTransactionAsync(async (txn) => {
    await completeOutboxItem(txn, row.outboxId);
    if (row.operation === 'PROFILE_PATCH' && serverEntity) {
      await upsertProfileRow(txn, ownerSub, serverEntity as ProfileResponse, 0);
    } else if (
      (row.operation === 'VEHICLE_CREATE' || row.operation === 'VEHICLE_PATCH') &&
      serverEntity
    ) {
      await upsertVehicleRow(txn, ownerSub, serverEntity as VehicleResponse, 0);
    } else if (row.operation === 'VEHICLE_DELETE') {
      await txn.runAsync(`DELETE FROM local_vehicles WHERE owner_sub = ? AND id = ?`, [
        ownerSub,
        row.entityId,
      ]);
    } else if (
      (row.operation === 'JOURNEY_CREATE' || row.operation === 'JOURNEY_PATCH') &&
      serverEntity
    ) {
      await upsertJourneyRow(txn, ownerSub, serverEntity as JourneyResponse, 0);
    } else if (row.operation === 'JOURNEY_DELETE') {
      await txn.runAsync(`DELETE FROM local_journeys WHERE owner_sub = ? AND id = ?`, [
        ownerSub,
        row.entityId,
      ]);
    } else if (
      (row.operation === 'JOURNEY_ROUTE_CREATE' || row.operation === 'JOURNEY_ROUTE_SELECT') &&
      serverEntity
    ) {
      await upsertJourneyRouteRow(txn, ownerSub, serverEntity as JourneyRouteResponse, 0);
    } else if (
      (row.operation === 'CHARGING_SESSION_CREATE' ||
        row.operation === 'CHARGING_SESSION_PATCH') &&
      serverEntity
    ) {
      await upsertChargingSessionRow(txn, ownerSub, serverEntity as ChargingSessionResponse, 0);
    } else if (row.operation === 'CHARGING_SESSION_DELETE') {
      await txn.runAsync(`DELETE FROM local_charging_sessions WHERE owner_sub = ? AND id = ?`, [
        ownerSub,
        row.entityId,
      ]);
    } else if (row.operation === 'BATTERY_RECORDS_CREATE') {
      await txn.runAsync(
        `UPDATE local_battery_records SET pending_sync = 0 WHERE owner_sub = ? AND id = ?`,
        [ownerSub, row.entityId],
      );
    }
  });
}

async function dispatchOutboxItem(row: SyncOutboxRow): Promise<unknown> {
  const payload = row.frozenPayloadJson ? JSON.parse(row.frozenPayloadJson) : undefined;
  switch (row.operation) {
    case 'PROFILE_PATCH':
      return evoraApi.patchMe(payload);
    case 'VEHICLE_CREATE':
      return (await evoraApi.createVehicle(payload)).data;
    case 'VEHICLE_PATCH':
      return evoraApi.patchVehicle(row.entityId, payload);
    case 'VEHICLE_DELETE':
      return evoraApi.deleteVehicle(row.entityId, row.expectedSyncVersion ?? 1);
    case 'JOURNEY_CREATE':
      return (await evoraApi.createJourney(payload)).data;
    case 'JOURNEY_PATCH':
      return evoraApi.patchJourney(row.entityId, payload);
    case 'JOURNEY_DELETE':
      return evoraApi.deleteJourney(row.entityId, row.expectedSyncVersion ?? 1);
    case 'JOURNEY_ROUTE_CREATE':
      return (await evoraApi.createJourneyRoute(payload.journeyId, payload.body)).data;
    case 'JOURNEY_ROUTE_SELECT':
      return evoraApi.selectJourneyRoute(payload.journeyId, payload.routeId);
    case 'CHARGING_SESSION_CREATE':
      return (await evoraApi.createChargingSession(payload)).data;
    case 'CHARGING_SESSION_PATCH':
      return evoraApi.patchChargingSession(row.entityId, payload);
    case 'CHARGING_SESSION_DELETE':
      return evoraApi.deleteChargingSession(row.entityId, row.expectedSyncVersion ?? 1);
    case 'BATTERY_RECORDS_CREATE':
      return evoraApi.createBatteryRecords([payload]);
    default:
      throw new Error(`Unsupported outbox operation: ${row.operation}`);
  }
}

export async function flushOutboxQueue(
  db: DatabaseExecutor,
  ownerSub: string,
  nowMs: number = Date.now(),
): Promise<{
  flushedCount: number;
  failedPermanentCount: number;
  conflictCount: number;
  stoppedReason: SyncRunSummary['stoppedReason'];
  lastError?: string;
}> {
  await recoverInFlightOutboxItems(db, ownerSub);
  const items = await listRunnableOutboxItems(db, ownerSub, nowMs);

  let flushedCount = 0;
  let failedPermanentCount = 0;
  let conflictCount = 0;

  for (const row of items) {
    await markOutboxInFlight(db, row.outboxId);
    try {
      const serverEntity = await dispatchOutboxItem(row);
      await markEntitySyncedState(db, ownerSub, row, serverEntity);
      flushedCount += 1;
    } catch (err) {
      if (!isEvoraApiError(err)) {
        await rescheduleOutboxRetry(
          db,
          row.outboxId,
          row.retryCount,
          err instanceof Error ? err.message : 'Unexpected sync failure',
          nowMs,
        );
        return {
          flushedCount,
          failedPermanentCount,
          conflictCount,
          stoppedReason: 'error',
          lastError: err instanceof Error ? err.message : 'Unexpected sync failure',
        };
      }

      const apiErr = err.apiError;
      if (apiErr.kind === 'NETWORK_OFFLINE') {
        await db.runAsync(`UPDATE sync_outbox SET status = 'PENDING' WHERE outbox_id = ?`, [
          row.outboxId,
        ]);
        return { flushedCount, failedPermanentCount, conflictCount, stoppedReason: 'offline' };
      }
      if (apiErr.kind === 'UNAUTHORIZED') {
        await db.runAsync(`UPDATE sync_outbox SET status = 'PENDING' WHERE outbox_id = ?`, [
          row.outboxId,
        ]);
        return {
          flushedCount,
          failedPermanentCount,
          conflictCount,
          stoppedReason: 'unauthorized',
          lastError: apiErr.message,
        };
      }
      if (apiErr.kind === 'FORBIDDEN_ACCOUNT_DELETED') {
        await db.runAsync(`UPDATE sync_outbox SET status = 'PENDING' WHERE outbox_id = ?`, [
          row.outboxId,
        ]);
        return {
          flushedCount,
          failedPermanentCount,
          conflictCount,
          stoppedReason: 'account_deleted',
          lastError: apiErr.message,
        };
      }

      if (apiErr.kind === 'GONE_RESOURCE_DELETED') {
        await markEntitySyncedState(db, ownerSub, {
          ...row,
          operation: row.entityType === 'VEHICLE'
            ? 'VEHICLE_DELETE'
            : row.entityType === 'JOURNEY'
              ? 'JOURNEY_DELETE'
              : row.operation,
        }, null);
        flushedCount += 1;
        continue;
      }

      if (apiErr.kind === 'CONFLICT_SYNC_VERSION') {
        await recordOutboxConflict(db, {
          ownerSub,
          outboxId: row.outboxId,
          entityType: apiErr.conflict.resourceType || row.entityType,
          entityId: row.entityId,
          expectedSyncVersion: apiErr.conflict.expectedSyncVersion,
          currentSyncVersion: apiErr.conflict.currentSyncVersion,
          localPayloadJson: row.frozenPayloadJson ?? '{}',
          serverRecordJson: apiErr.conflict.record
            ? JSON.stringify(apiErr.conflict.record)
            : null,
          errorMessage: apiErr.message,
        });
        conflictCount += 1;
        continue;
      }

      if (
        apiErr.kind === 'VALIDATION_ERROR' ||
        apiErr.kind === 'CONFLICT_IDEMPOTENCY' ||
        apiErr.kind === 'NOT_FOUND' ||
        apiErr.kind === 'FORBIDDEN' ||
        apiErr.kind === 'CONTRACT_MISMATCH'
      ) {
        await markOutboxFailedPermanent(db, row.outboxId, apiErr.message);
        failedPermanentCount += 1;
        continue;
      }

      // Retryable: TIMEOUT, NETWORK_TRANSPORT_ERROR, SERVER_ERROR, RATE_LIMITED
      const next = await rescheduleOutboxRetry(
        db,
        row.outboxId,
        row.retryCount,
        apiErr.message,
        nowMs,
      );
      if (next.status === 'FAILED_PERMANENT') {
        failedPermanentCount += 1;
      }
      return {
        flushedCount,
        failedPermanentCount,
        conflictCount,
        stoppedReason: 'error',
        lastError: apiErr.message,
      };
    }
  }

  return { flushedCount, failedPermanentCount, conflictCount, stoppedReason: 'completed' };
}

export async function pullIncrementalChanges(
  db: DatabaseExecutor,
  ownerSub: string,
  limit: number = APP_CONSTANTS.syncPageLimit,
): Promise<{ pulledChangeCount: number; latestCursor: number; fullResyncTriggered: boolean }> {
  let meta = await getSyncMeta(db, ownerSub);
  let cursor = meta.syncCursor;
  let pulledChangeCount = 0;
  let fullResyncTriggered = false;
  let resyncRestartCount = 0;

  for (let pageGuard = 0; pageGuard < 200; pageGuard += 1) {
    const page = await evoraApi.pullSyncChanges(cursor, limit);
    const applied = await applySyncChangesPageAtomic(db, ownerSub, page);

    if (applied.resetTriggered) {
      fullResyncTriggered = true;
      cursor = 0;
      resyncRestartCount += 1;
      if (resyncRestartCount > 1) {
        break;
      }
      continue;
    }

    pulledChangeCount += applied.appliedCount;
    cursor = page.nextCursor;
    meta = await getSyncMeta(db, ownerSub);

    if (!page.hasMore) {
      break;
    }
  }

  return {
    pulledChangeCount,
    latestCursor: meta.syncCursor,
    fullResyncTriggered,
  };
}

export async function runFullSyncCycle(
  db: DatabaseExecutor,
  ownerSub: string,
  nowMs: number = Date.now(),
): Promise<SyncRunSummary> {
  const existing = activeSyncLocks.get(ownerSub);
  if (existing) {
    return existing;
  }

  const task = (async (): Promise<SyncRunSummary> => {
    const flush = await flushOutboxQueue(db, ownerSub, nowMs);
    if (flush.stoppedReason !== 'completed') {
      const meta = await getSyncMeta(db, ownerSub);
      return {
        ...flush,
        pulledChangeCount: 0,
        latestCursor: meta.syncCursor,
        fullResyncTriggered: false,
      };
    }

    try {
      const pull = await pullIncrementalChanges(db, ownerSub);
      return {
        ...flush,
        ...pull,
        stoppedReason: 'completed',
      };
    } catch (err) {
      const meta = await getSyncMeta(db, ownerSub);
      const kind = isEvoraApiError(err) ? err.apiError.kind : 'error';
      return {
        ...flush,
        pulledChangeCount: 0,
        latestCursor: meta.syncCursor,
        fullResyncTriggered: false,
        stoppedReason:
          kind === 'NETWORK_OFFLINE'
            ? 'offline'
            : kind === 'UNAUTHORIZED'
              ? 'unauthorized'
              : kind === 'FORBIDDEN_ACCOUNT_DELETED'
                ? 'account_deleted'
                : 'error',
        lastError: err instanceof Error ? err.message : 'Incremental pull failed',
      };
    }
  })();

  activeSyncLocks.set(ownerSub, task);
  try {
    return await task;
  } finally {
    activeSyncLocks.delete(ownerSub);
  }
}

// --- Offline-First Creation & Mutation Helpers ---

export async function createVehicleOfflineFirst(
  db: DatabaseExecutor,
  ownerSub: string,
  input: {
    batterySpecId: string;
    nickname: string;
    registrationNumber?: string | null;
    vin?: string | null;
    minReserveSocPct?: number;
    targetChargeSocPct?: number;
    defaultVehicle?: boolean;
  },
): Promise<VehicleResponse> {
  const id = generateUuidV4();
  const now = new Date().toISOString();
  const row: VehicleResponse = {
    id,
    batterySpecId: input.batterySpecId,
    nickname: input.nickname.trim(),
    registrationNumber: input.registrationNumber?.trim() || null,
    vin: input.vin?.trim() || null,
    telemetryCapability: 'NONE',
    telemetryProvider: null,
    minReserveSocPct: input.minReserveSocPct ?? 15,
    targetChargeSocPct: input.targetChargeSocPct ?? 80,
    defaultVehicle: input.defaultVehicle ?? false,
    vehicleStatus: 'ACTIVE',
    syncVersion: 1,
    changeSeq: 0,
    clientUpdatedAt: now,
    createdAt: now,
    updatedAt: now,
  };

  await db.withExclusiveTransactionAsync(async (txn) => {
    await upsertVehicleRow(txn, ownerSub, row, 1);
    await enqueueOutboxMutation(txn, {
      ownerSub,
      entityType: 'VEHICLE',
      entityId: id,
      operation: 'VEHICLE_CREATE',
      method: 'POST',
      path: '/api/v1/vehicles',
      idempotentCreateId: id,
      nowIso: now,
      frozenPayload: {
        id,
        batterySpecId: row.batterySpecId,
        nickname: row.nickname,
        registrationNumber: row.registrationNumber,
        vin: row.vin,
        telemetryCapability: row.telemetryCapability,
        minReserveSocPct: row.minReserveSocPct,
        targetChargeSocPct: row.targetChargeSocPct,
        defaultVehicle: row.defaultVehicle,
        clientUpdatedAt: now,
      },
    });
  });

  return row;
}

export async function updateVehicleOfflineFirst(
  db: DatabaseExecutor,
  ownerSub: string,
  existing: VehicleResponse,
  patch: {
    nickname?: string;
    minReserveSocPct?: number;
    targetChargeSocPct?: number;
    defaultVehicle?: boolean;
  },
): Promise<VehicleResponse> {
  const now = new Date().toISOString();
  const updated: VehicleResponse = {
    ...existing,
    nickname: patch.nickname !== undefined ? patch.nickname.trim() : existing.nickname,
    minReserveSocPct:
      patch.minReserveSocPct !== undefined
        ? patch.minReserveSocPct
        : existing.minReserveSocPct,
    targetChargeSocPct:
      patch.targetChargeSocPct !== undefined
        ? patch.targetChargeSocPct
        : existing.targetChargeSocPct,
    defaultVehicle:
      patch.defaultVehicle !== undefined ? patch.defaultVehicle : existing.defaultVehicle,
    updatedAt: now,
    clientUpdatedAt: now,
  };

  await db.withExclusiveTransactionAsync(async (txn) => {
    await upsertVehicleRow(txn, ownerSub, updated, 1);
    await enqueueOutboxMutation(txn, {
      ownerSub,
      entityType: 'VEHICLE',
      entityId: existing.id,
      operation: 'VEHICLE_PATCH',
      method: 'PATCH',
      path: `/api/v1/vehicles/${existing.id}`,
      expectedSyncVersion: existing.syncVersion,
      nowIso: now,
      frozenPayload: {
        expectedSyncVersion: existing.syncVersion,
        ...patch,
        clientUpdatedAt: now,
      },
    });
  });

  return updated;
}

export async function deleteEntityOfflineFirst(
  db: DatabaseExecutor,
  ownerSub: string,
  entityType: 'VEHICLE' | 'JOURNEY' | 'CHARGING_SESSION',
  entityId: string,
  expectedSyncVersion: number,
): Promise<void> {
  const now = new Date().toISOString();
  const opMap: Record<typeof entityType, { op: OutboxOperation; path: string; table: string }> = {
    VEHICLE: {
      op: 'VEHICLE_DELETE',
      path: `/api/v1/vehicles/${entityId}`,
      table: 'local_vehicles',
    },
    JOURNEY: {
      op: 'JOURNEY_DELETE',
      path: `/api/v1/journeys/${entityId}`,
      table: 'local_journeys',
    },
    CHARGING_SESSION: {
      op: 'CHARGING_SESSION_DELETE',
      path: `/api/v1/charging-sessions/${entityId}`,
      table: 'local_charging_sessions',
    },
  };
  const cfg = opMap[entityType];

  await db.withExclusiveTransactionAsync(async (txn) => {
    await txn.runAsync(`UPDATE ${cfg.table} SET deleted_at = ?, pending_sync = 1 WHERE owner_sub = ? AND id = ?`, [
      now,
      ownerSub,
      entityId,
    ]);
    await enqueueOutboxMutation(txn, {
      ownerSub,
      entityType,
      entityId,
      operation: cfg.op,
      method: 'DELETE',
      path: cfg.path,
      expectedSyncVersion,
      nowIso: now,
    });
  });
}

export async function createJourneyOfflineFirst(
  db: DatabaseExecutor,
  ownerSub: string,
  input: {
    vehicleId: string;
    vehicleMinReserveSocPct: number;
    title?: string | null;
    originName: string;
    originLatitude: number;
    originLongitude: number;
    destinationName: string;
    destinationLatitude: number;
    destinationLongitude: number;
    initialSocPct: number;
    targetArrivalSocPct: number;
    waypointsSummary?: WaypointsSummaryV1 | null;
  },
): Promise<{ journey: JourneyResponse; route: JourneyRouteResponse | null }> {
  if (input.waypointsSummary) {
    WaypointsSummaryV1Schema.parse(input.waypointsSummary);
  }
  const journeyId = generateUuidV4();
  const now = new Date().toISOString();
  const warning = input.targetArrivalSocPct < input.vehicleMinReserveSocPct;

  const journey: JourneyResponse = {
    id: journeyId,
    vehicleId: input.vehicleId,
    title: input.title?.trim() || null,
    originName: input.originName.trim(),
    originLatitude: input.originLatitude,
    originLongitude: input.originLongitude,
    destinationName: input.destinationName.trim(),
    destinationLatitude: input.destinationLatitude,
    destinationLongitude: input.destinationLongitude,
    initialSocPct: input.initialSocPct,
    initialSocSource: 'MANUAL',
    targetArrivalSocPct: input.targetArrivalSocPct,
    vehicleMinReserveSocPct: input.vehicleMinReserveSocPct,
    targetBelowReserveWarning: warning,
    plannedDepartureAt: null,
    actualStartedAt: null,
    actualCompletedAt: null,
    journeyStatus: 'PLANNED',
    offlineCreated: true,
    syncVersion: 1,
    changeSeq: 0,
    clientUpdatedAt: now,
    createdAt: now,
    updatedAt: now,
  };

  let route: JourneyRouteResponse | null = null;
  if (input.waypointsSummary) {
    const routeId = generateUuidV4();
    const stopsCount = input.waypointsSummary.waypoints.filter(
      (w) => w.type === 'CHARGING_STOP',
    ).length;
    route = {
      id: routeId,
      journeyId,
      routeVersion: 1,
      routeSource: 'MANUAL',
      totalDistanceKm: 130,
      estimatedDurationMinutes: 210,
      estimatedEnergyKwh: 22.5,
      estimatedArrivalSocPct: input.targetArrivalSocPct,
      predictedChargingStops: stopsCount,
      encodedPolyline: null,
      waypointsSummary: input.waypointsSummary,
      confidenceLevel: 'MEDIUM',
      selected: true,
      syncVersion: 1,
      changeSeq: 0,
      clientUpdatedAt: now,
      createdAt: now,
      updatedAt: now,
    };
  }

  await db.withExclusiveTransactionAsync(async (txn) => {
    await upsertJourneyRow(txn, ownerSub, journey, 1);
    await enqueueOutboxMutation(txn, {
      ownerSub,
      entityType: 'JOURNEY',
      entityId: journeyId,
      operation: 'JOURNEY_CREATE',
      method: 'POST',
      path: '/api/v1/journeys',
      idempotentCreateId: journeyId,
      nowIso: now,
      frozenPayload: {
        id: journeyId,
        vehicleId: journey.vehicleId,
        title: journey.title,
        originName: journey.originName,
        originLatitude: journey.originLatitude,
        originLongitude: journey.originLongitude,
        destinationName: journey.destinationName,
        destinationLatitude: journey.destinationLatitude,
        destinationLongitude: journey.destinationLongitude,
        initialSocPct: journey.initialSocPct,
        initialSocSource: 'MANUAL',
        targetArrivalSocPct: journey.targetArrivalSocPct,
        offlineCreated: true,
        clientUpdatedAt: now,
      },
    });

    if (route) {
      await upsertJourneyRouteRow(txn, ownerSub, route, 1);
      await enqueueOutboxMutation(txn, {
        ownerSub,
        entityType: 'JOURNEY_ROUTE',
        entityId: route.id,
        operation: 'JOURNEY_ROUTE_CREATE',
        method: 'POST',
        path: `/api/v1/journeys/${journeyId}/routes`,
        idempotentCreateId: route.id,
        nowIso: now,
        frozenPayload: {
          journeyId,
          body: {
            id: route.id,
            routeSource: 'MANUAL',
            totalDistanceKm: route.totalDistanceKm,
            estimatedDurationMinutes: route.estimatedDurationMinutes,
            estimatedEnergyKwh: route.estimatedEnergyKwh,
            estimatedArrivalSocPct: route.estimatedArrivalSocPct,
            predictedChargingStops: route.predictedChargingStops,
            waypointsSummary: route.waypointsSummary,
            confidenceLevel: 'MEDIUM',
            selected: true,
            clientUpdatedAt: now,
          },
        },
      });
    }
  });

  return { journey, route };
}

export async function logChargingSessionOfflineFirst(
  db: DatabaseExecutor,
  ownerSub: string,
  input: {
    vehicleId: string;
    journeyId?: string | null;
    stationId?: string | null;
    adHocLocationName?: string | null;
    startSocPct?: number | null;
    endSocPct?: number | null;
    energyDeliveredKwh?: number | null;
    totalCostInr?: number | null;
  },
): Promise<ChargingSessionResponse> {
  const id = generateUuidV4();
  const now = new Date().toISOString();
  const session: ChargingSessionResponse = {
    id,
    vehicleId: input.vehicleId,
    journeyId: input.journeyId ?? null,
    stationId: input.stationId ?? null,
    connectorId: null,
    adHocLocationName: input.adHocLocationName?.trim() || null,
    sessionStatus: input.endSocPct !== undefined && input.endSocPct !== null ? 'COMPLETED' : 'IN_PROGRESS',
    dataSource: 'MANUAL',
    startedAt: now,
    endedAt: input.endSocPct !== undefined && input.endSocPct !== null ? now : null,
    startSocPct: input.startSocPct ?? null,
    endSocPct: input.endSocPct ?? null,
    energyDeliveredKwh: input.energyDeliveredKwh ?? null,
    peakPowerKw: null,
    totalCostInr: input.totalCostInr ?? null,
    syncVersion: 1,
    changeSeq: 0,
    clientUpdatedAt: now,
    createdAt: now,
    updatedAt: now,
  };

  await db.withExclusiveTransactionAsync(async (txn) => {
    await upsertChargingSessionRow(txn, ownerSub, session, 1);
    await enqueueOutboxMutation(txn, {
      ownerSub,
      entityType: 'CHARGING_SESSION',
      entityId: id,
      operation: 'CHARGING_SESSION_CREATE',
      method: 'POST',
      path: '/api/v1/charging-sessions',
      idempotentCreateId: id,
      nowIso: now,
      frozenPayload: {
        id,
        vehicleId: session.vehicleId,
        journeyId: session.journeyId,
        stationId: session.stationId,
        adHocLocationName: session.adHocLocationName,
        sessionStatus: session.sessionStatus,
        dataSource: session.dataSource,
        startedAt: session.startedAt,
        endedAt: session.endedAt,
        startSocPct: session.startSocPct,
        endSocPct: session.endSocPct,
        energyDeliveredKwh: session.energyDeliveredKwh,
        totalCostInr: session.totalCostInr,
        clientUpdatedAt: now,
      },
    });
  });

  return session;
}

export async function logBatteryObservationOfflineFirst(
  db: DatabaseExecutor,
  ownerSub: string,
  input: {
    vehicleId: string;
    journeyId?: string | null;
    socPct: number;
    odometerKm?: number | null;
  },
): Promise<void> {
  const id = generateUuidV4();
  const now = new Date().toISOString();
  await db.withExclusiveTransactionAsync(async (txn) => {
    await upsertBatteryRecordRow(
      txn,
      ownerSub,
      {
        id,
        vehicleId: input.vehicleId,
        journeyId: input.journeyId ?? null,
        journeyRouteId: null,
        recordedAt: now,
        dataSource: 'MANUAL',
        socPct: input.socPct,
        sohPct: null,
        estimatedRemainingRangeKm: null,
        odometerKm: input.odometerKm ?? null,
        distanceDeltaKm: null,
        energyConsumedKwh: null,
        avgConsumptionWhPerKm: null,
        batteryTempCelsius: null,
        ambientTempCelsius: null,
        latitude: null,
        longitude: null,
        changeSeq: 0,
        clientUpdatedAt: now,
        createdAt: now,
      },
      1,
    );
    await enqueueOutboxMutation(txn, {
      ownerSub,
      entityType: 'BATTERY_RECORD',
      entityId: id,
      operation: 'BATTERY_RECORDS_CREATE',
      method: 'POST',
      path: '/api/v1/battery-records',
      idempotentCreateId: id,
      nowIso: now,
      frozenPayload: {
        id,
        vehicleId: input.vehicleId,
        journeyId: input.journeyId ?? null,
        recordedAt: now,
        dataSource: 'MANUAL',
        socPct: input.socPct,
        odometerKm: input.odometerKm ?? null,
        clientUpdatedAt: now,
      },
    });
  });
}

// --- Conflict Resolution ---

export async function resolveConflictAcceptServer(
  db: DatabaseExecutor,
  ownerSub: string,
  conflict: SyncConflictRow,
): Promise<void> {
  await db.withExclusiveTransactionAsync(async (txn) => {
    if (conflict.serverRecordJson) {
      const serverObj = JSON.parse(conflict.serverRecordJson);
      if (conflict.entityType === 'VEHICLE') {
        await upsertVehicleRow(txn, ownerSub, serverObj as VehicleResponse, 0);
      } else if (conflict.entityType === 'JOURNEY') {
        await upsertJourneyRow(txn, ownerSub, serverObj as JourneyResponse, 0);
      } else if (conflict.entityType === 'CHARGING_SESSION') {
        await upsertChargingSessionRow(txn, ownerSub, serverObj as ChargingSessionResponse, 0);
      } else if (conflict.entityType === 'USER_PROFILE') {
        await upsertProfileRow(txn, ownerSub, serverObj as ProfileResponse, 0);
      }
    }
    await resolveConflictRow(txn, conflict.conflictId, 'ACCEPTED_SERVER');
  });
}

export async function resolveConflictOverwriteWithLocal(
  db: DatabaseExecutor,
  ownerSub: string,
  conflict: SyncConflictRow,
): Promise<void> {
  const payload = JSON.parse(conflict.localPayloadJson || '{}') as Record<string, unknown>;
  const now = new Date().toISOString();
  const nextPayload = {
    ...payload,
    expectedSyncVersion: conflict.currentSyncVersion,
    clientUpdatedAt: now,
  };
  const opMap: Record<string, { op: OutboxOperation; path: string }> = {
    VEHICLE: { op: 'VEHICLE_PATCH', path: `/api/v1/vehicles/${conflict.entityId}` },
    JOURNEY: { op: 'JOURNEY_PATCH', path: `/api/v1/journeys/${conflict.entityId}` },
    CHARGING_SESSION: {
      op: 'CHARGING_SESSION_PATCH',
      path: `/api/v1/charging-sessions/${conflict.entityId}`,
    },
    USER_PROFILE: { op: 'PROFILE_PATCH', path: '/api/v1/me' },
  };
  const cfg = opMap[conflict.entityType];
  if (!cfg) {
    throw new Error(`Unsupported conflict entityType: ${conflict.entityType}`);
  }

  await db.withExclusiveTransactionAsync(async (txn) => {
    await resolveConflictRow(txn, conflict.conflictId, 'OVERWROTE_WITH_LOCAL');
    await enqueueOutboxMutation(txn, {
      ownerSub,
      entityType: conflict.entityType,
      entityId: conflict.entityId,
      operation: cfg.op,
      method: 'PATCH',
      path: cfg.path,
      expectedSyncVersion: conflict.currentSyncVersion,
      frozenPayload: nextPayload,
      nowIso: now,
    });
  });
}

// --- Guest Draft Promotion ---

/**
 * Promotes an anonymous or saved draft into an offline-first synced Journey + optional Route
 * only after user selects a valid vehicle. Deletes the source draft ONLY after local commit succeeds.
 */
export async function promoteDraftToJourney(
  db: DatabaseExecutor,
  ownerSub: string,
  draftId: string,
  selectedVehicle: VehicleResponse,
): Promise<{ journey: JourneyResponse; route: JourneyRouteResponse | null }> {
  if (!ownerSub || ownerSub === ANONYMOUS_DRAFT_OWNER) {
    throw new Error('Sign in is required before promoting a draft to a synced journey.');
  }
  const draft = await getJourneyDraft(db, draftId);
  if (!draft) {
    throw new Error('Draft not found.');
  }
  const parsedWaypoints = draft.waypointsSummaryJson
    ? WaypointsSummaryV1Schema.parse(JSON.parse(draft.waypointsSummaryJson))
    : null;

  const created = await createJourneyOfflineFirst(db, ownerSub, {
    vehicleId: selectedVehicle.id,
    vehicleMinReserveSocPct: selectedVehicle.minReserveSocPct,
    title: draft.title ?? `${draft.originName} -> ${draft.destinationName}`,
    originName: draft.originName,
    originLatitude: draft.originLatitude,
    originLongitude: draft.originLongitude,
    destinationName: draft.destinationName,
    destinationLatitude: draft.destinationLatitude,
    destinationLongitude: draft.destinationLongitude,
    initialSocPct: draft.initialSocPct,
    targetArrivalSocPct: draft.targetArrivalSocPct,
    waypointsSummary: parsedWaypoints,
  });

  // Only delete guest/local draft AFTER transactional creation + outbox enqueue succeeded
  await deleteJourneyDraft(db, draftId);
  return created;
}

// --- Account Isolation & Deletion Inspection ---

export async function checkPendingDataBeforeAccountAction(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<{ pendingOutboxCount: number; openConflictCount: number }> {
  const [pendingOutboxCount, conflicts] = await Promise.all([
    countPendingOutboxItems(db, ownerSub),
    listOpenSyncConflicts(db, ownerSub),
  ]);
  return {
    pendingOutboxCount,
    openConflictCount: conflicts.length,
  };
}

export async function eraseAccountOnServerAndDevice(
  db: DatabaseExecutor,
  ownerSub: string,
  launchKeycloakDelete: () => Promise<{ refreshRejected: boolean }>,
): Promise<{ serverDeleted: boolean; refreshRejected: boolean }> {
  // Step 1 (mandatory order per ACCOUNT_DELETION.md): Delete EVORA server DB data FIRST
  const res = await evoraApi.deleteMeAccount();
  if (!res.evoraDataDeleted) {
    throw new Error('Backend did not confirm EVORA account deletion.');
  }

  // Step 2: Launch Keycloak delete_account flow and wipe local data + tokens
  const kc = await launchKeycloakDelete();
  await wipeUserOwnedData(db, ownerSub, true);
  return { serverDeleted: true, refreshRejected: kc.refreshRejected };
}
