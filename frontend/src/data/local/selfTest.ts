import { initializeAndMigrateDatabase } from './db';
import {
  deleteJourneyDraft,
  enqueueOutboxMutation,
  getLocalJourneyById,
  listAnonymousJourneyDrafts,
  listLocalRoutesForJourney,
  listRunnableOutboxItems,
  recoverInFlightOutboxItems,
  saveJourneyDraft,
  upsertJourneyRouteRow,
  upsertJourneyRow,
  upsertVehicleRow,
  wipeUserOwnedData,
} from './repositories';
import type { DatabaseExecutor } from './types';
import { generateUuidV4 } from './uuid';

export interface SqliteSelfTestCheck {
  name: string;
  passed: boolean;
  details: string;
}

export interface SqliteSelfTestReport {
  allPassed: boolean;
  userVersion: number;
  foreignKeysEnabled: boolean;
  journalMode: string;
  checks: SqliteSelfTestCheck[];
  executedAt: string;
}

/**
 * Executes non-destructive self-checks against an isolated namespace inside the
 * live SQLite database (cleaning up its own test owner namespace afterwards) so
 * Stage 9 Android device verification can exercise real native SQLite on device.
 */
export async function runSqliteSelfTest(db: DatabaseExecutor): Promise<SqliteSelfTestReport> {
  const checks: SqliteSelfTestCheck[] = [];
  const testOwner = `selftest-${generateUuidV4()}`;
  const nowIso = new Date().toISOString();

  const userVersion = await initializeAndMigrateDatabase(db);
  const fkRow = await db.getFirstAsync<{ foreign_keys: number }>('PRAGMA foreign_keys;');
  const jmRow = await db.getFirstAsync<{ journal_mode: string }>('PRAGMA journal_mode;');
  const foreignKeysEnabled = (fkRow?.foreign_keys ?? 0) === 1;
  const journalMode = jmRow?.journal_mode ?? 'unknown';

  checks.push({
    name: 'pragma_fk_and_migration',
    passed: userVersion >= 1 && foreignKeysEnabled,
    details: `user_version=${userVersion}, foreign_keys=${foreignKeysEnabled}, journal_mode=${journalMode}`,
  });

  // 1. Foreign key rejection when inserting journey without parent vehicle
  let fkRejected = false;
  try {
    await upsertJourneyRow(db, testOwner, {
      id: generateUuidV4(),
      vehicleId: generateUuidV4(),
      title: 'Orphan Journey',
      originName: 'Kochi',
      originLatitude: 9.93,
      originLongitude: 76.26,
      destinationName: 'Munnar',
      destinationLatitude: 10.08,
      destinationLongitude: 77.05,
      initialSocPct: 80,
      initialSocSource: 'MANUAL',
      targetArrivalSocPct: 20,
      vehicleMinReserveSocPct: 15,
      targetBelowReserveWarning: false,
      plannedDepartureAt: null,
      actualStartedAt: null,
      actualCompletedAt: null,
      journeyStatus: 'PLANNED',
      offlineCreated: true,
      syncVersion: 1,
      changeSeq: 1,
      clientUpdatedAt: nowIso,
      createdAt: nowIso,
      updatedAt: nowIso,
    });
  } catch {
    fkRejected = true;
  }
  checks.push({
    name: 'foreign_key_enforcement',
    passed: fkRejected,
    details: fkRejected ? 'Orphan journey rejected by SQLite FK' : 'FK did not reject orphan!',
  });

  // 2. Transactional rollback check
  const rollbackVehicleId = generateUuidV4();
  try {
    await db.withExclusiveTransactionAsync(async (txn) => {
      await upsertVehicleRow(txn, testOwner, {
        id: rollbackVehicleId,
        batterySpecId: generateUuidV4(),
        nickname: 'Rollback Car',
        registrationNumber: null,
        vin: null,
        telemetryCapability: 'NONE',
        telemetryProvider: null,
        minReserveSocPct: 15,
        targetChargeSocPct: 80,
        defaultVehicle: true,
        vehicleStatus: 'ACTIVE',
        syncVersion: 1,
        changeSeq: 1,
        clientUpdatedAt: nowIso,
        createdAt: nowIso,
        updatedAt: nowIso,
      });
      throw new Error('simulated crash mid-transaction');
    });
  } catch {
    // Expected
  }
  const rolledBack = await db.getFirstAsync<{ id: string }>(
    `SELECT id FROM local_vehicles WHERE owner_sub = ? AND id = ?`,
    [testOwner, rollbackVehicleId],
  );
  checks.push({
    name: 'transaction_rollback',
    passed: rolledBack === null,
    details: rolledBack === null ? 'Rolled back cleanly on error' : 'Row leaked after exception!',
  });

  // 3. Full CRUD + cascade delete + outbox queue & crash recovery
  const vehicleId = generateUuidV4();
  const journeyId = generateUuidV4();
  const routeId = generateUuidV4();

  await upsertVehicleRow(db, testOwner, {
    id: vehicleId,
    batterySpecId: generateUuidV4(),
    nickname: 'Nexon EV',
    registrationNumber: 'KL07EV0001',
    vin: null,
    telemetryCapability: 'NONE',
    telemetryProvider: null,
    minReserveSocPct: 15,
    targetChargeSocPct: 80,
    defaultVehicle: true,
    vehicleStatus: 'ACTIVE',
    syncVersion: 1,
    changeSeq: 1,
    clientUpdatedAt: nowIso,
    createdAt: nowIso,
    updatedAt: nowIso,
  });

  await upsertJourneyRow(db, testOwner, {
    id: journeyId,
    vehicleId,
    title: 'Kochi to Munnar',
    originName: 'Kochi',
    originLatitude: 9.93,
    originLongitude: 76.26,
    destinationName: 'Munnar',
    destinationLatitude: 10.08,
    destinationLongitude: 77.05,
    initialSocPct: 85,
    initialSocSource: 'MANUAL',
    targetArrivalSocPct: 20,
    vehicleMinReserveSocPct: 15,
    targetBelowReserveWarning: false,
    plannedDepartureAt: null,
    actualStartedAt: null,
    actualCompletedAt: null,
    journeyStatus: 'PLANNED',
    offlineCreated: true,
    syncVersion: 1,
    changeSeq: 2,
    clientUpdatedAt: nowIso,
    createdAt: nowIso,
    updatedAt: nowIso,
  });

  await upsertJourneyRouteRow(db, testOwner, {
    id: routeId,
    journeyId,
    routeVersion: 1,
    routeSource: 'OFFLINE_CACHE',
    totalDistanceKm: 130.5,
    estimatedDurationMinutes: 240,
    estimatedEnergyKwh: 21.4,
    estimatedArrivalSocPct: 32,
    predictedChargingStops: 1,
    encodedPolyline: 'abc123',
    waypointsSummary: {
      schemaVersion: 1,
      waypoints: [
        { sequence: 0, type: 'ORIGIN', latitude: 9.93, longitude: 76.26, name: 'Kochi' },
        { sequence: 1, type: 'DESTINATION', latitude: 10.08, longitude: 77.05, name: 'Munnar' },
      ],
    },
    confidenceLevel: 'MEDIUM',
    selected: true,
    syncVersion: 1,
    changeSeq: 3,
    clientUpdatedAt: nowIso,
    createdAt: nowIso,
    updatedAt: nowIso,
  });

  const savedJourney = await getLocalJourneyById(db, testOwner, journeyId);
  const savedRoutes = await listLocalRoutesForJourney(db, testOwner, journeyId);
  checks.push({
    name: 'crud_and_waypoint_roundtrip',
    passed:
      savedJourney !== null &&
      savedRoutes.length === 1 &&
      savedRoutes[0].waypointsSummary?.waypoints.length === 2,
    details: `journey=${Boolean(savedJourney)}, routes=${savedRoutes.length}`,
  });

  // Delete parent vehicle -> cascade deletes journey + route
  await db.runAsync(`DELETE FROM local_vehicles WHERE owner_sub = ? AND id = ?`, [
    testOwner,
    vehicleId,
  ]);
  const cascadedRoutes = await listLocalRoutesForJourney(db, testOwner, journeyId);
  checks.push({
    name: 'cascade_delete',
    passed: cascadedRoutes.length === 0,
    details: `routesAfterVehicleDelete=${cascadedRoutes.length}`,
  });

  // 4. Outbox enqueue + IN_FLIGHT crash recovery + anonymous draft roundtrip
  const outboxItem = await enqueueOutboxMutation(db, {
    ownerSub: testOwner,
    entityType: 'VEHICLE',
    entityId: vehicleId,
    operation: 'VEHICLE_CREATE',
    method: 'POST',
    path: '/api/v1/vehicles',
    frozenPayload: { id: vehicleId, nickname: 'Queued' },
    idempotentCreateId: vehicleId,
  });
  await db.runAsync(`UPDATE sync_outbox SET status = 'IN_FLIGHT' WHERE outbox_id = ?`, [
    outboxItem.outboxId,
  ]);
  const recoveredCount = await recoverInFlightOutboxItems(db, testOwner);
  const runnable = await listRunnableOutboxItems(db, testOwner);
  checks.push({
    name: 'outbox_crash_recovery',
    passed: recoveredCount === 1 && runnable.length === 1,
    details: `recovered=${recoveredCount}, runnable=${runnable.length}`,
  });

  const tempDraft = await saveJourneyDraft(db, {
    ownerSub: 'ANONYMOUS_DRAFT',
    title: 'SelfTest Anonymous Draft',
    vehicleId: null,
    specId: null,
    originName: 'Kochi',
    originLatitude: 9.93,
    originLongitude: 76.26,
    destinationName: 'Alleppey',
    destinationLatitude: 9.49,
    destinationLongitude: 76.33,
    initialSocPct: 80,
    targetArrivalSocPct: 30,
    waypointsSummaryJson: null,
  });
  const guestDrafts = await listAnonymousJourneyDrafts(db);
  const draftFound = guestDrafts.some((d) => d.draftId === tempDraft.draftId);
  await deleteJourneyDraft(db, tempDraft.draftId);
  checks.push({
    name: 'anonymous_draft_roundtrip',
    passed: draftFound,
    details: `draftPersisted=${draftFound}`,
  });

  // Cleanup test namespace completely
  await wipeUserOwnedData(db, testOwner, true);

  return {
    allPassed: checks.every((c) => c.passed),
    userVersion,
    foreignKeysEnabled,
    journalMode,
    checks,
    executedAt: new Date().toISOString(),
  };
}
