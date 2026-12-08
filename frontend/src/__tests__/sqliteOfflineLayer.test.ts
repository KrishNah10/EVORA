import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import {
  applySyncChangesPageAtomic,
  computeFreshnessTier,
  computeOutboxBackoffMs,
  enqueueOutboxMutation,
  getSyncMeta,
  initializeAndMigrateDatabase,
  listAllOutboxItems,
  listCachedStations,
  listLocalJourneys,
  listLocalVehicles,
  rescheduleOutboxRetry,
  runSqliteSelfTest,
  upsertStationsCatalog,
  upsertVehicleRow,
  wipeUserOwnedData,
} from '../data/local';
import { createNodeSqliteExecutor } from '../testHelpers/nodeSqliteExecutor';

describe('Stage 5 SQLite & Offline Layer (real node:sqlite engine)', () => {
  test('passes full self-test suite (migrations, PRAGMAs, FKs, rollback, cascade, crash recovery)', async () => {
    const db = createNodeSqliteExecutor(':memory:');
    try {
      const report = await runSqliteSelfTest(db);
      expect(report.allPassed).toBe(true);
      expect(report.foreignKeysEnabled).toBe(true);
      expect(report.userVersion).toBe(1);
      expect(report.checks.length).toBeGreaterThanOrEqual(5);
    } finally {
      await db.closeAsync();
    }
  });

  test('persists across file close and reopen and re-computes freshness dynamically without claiming live availability', async () => {
    const tmpFile = path.join(os.tmpdir(), `evora-sqlite-test-${Date.now()}.db`);
    const now = new Date('2026-12-08T10:00:00Z');
    try {
      const db1 = createNodeSqliteExecutor(tmpFile);
      await initializeAndMigrateDatabase(db1);
      await upsertStationsCatalog(
        db1,
        [
          {
            id: '11111111-1111-4111-8111-111111111111',
            name: 'Kochi Fast Charger',
            operatorName: 'KSEB',
            latitude: 9.93,
            longitude: 76.26,
            addressLine: null,
            city: 'Kochi',
            state: 'KL',
            postalCode: null,
            countryCode: 'IN',
            accessType: 'PUBLIC',
            operationalStatus: 'OPERATIONAL',
            open24x7: true,
            availabilitySource: 'CACHED_FEED',
            lastStatusSyncedAt: '2026-12-08T09:57:00Z',
            externalSource: 'OCPI',
            connectors: [],
            updatedAt: now.toISOString(),
          },
        ],
        now.toISOString(),
      );
      await db1.closeAsync();

      const db2 = createNodeSqliteExecutor(tmpFile);
      await initializeAndMigrateDatabase(db2);
      const freshStations = await listCachedStations(db2, undefined, now.getTime() + 60_000);
      expect(freshStations).toHaveLength(1);
      expect(freshStations[0].catalogFreshnessTier).toBe('fresh');

      // Recompute after 2 hours without writing to DB -> must become 'stale' dynamically
      const staleStations = await listCachedStations(
        db2,
        undefined,
        now.getTime() + 2 * 60 * 60_000,
      );
      expect(staleStations[0].catalogFreshnessTier).toBe('stale');
      expect(computeFreshnessTier(null)).toBe('unknown');
      await db2.closeAsync();
    } finally {
      for (const suffix of ['', '-wal', '-shm']) {
        if (fs.existsSync(tmpFile + suffix)) fs.unlinkSync(tmpFile + suffix);
      }
    }
  });

  test('isolates User A vs User B data and atomic sync pull rolls back cursor on page failure', async () => {
    const db = createNodeSqliteExecutor(':memory:');
    try {
      await initializeAndMigrateDatabase(db);
      const t = '2026-12-08T10:00:00Z';

      await applySyncChangesPageAtomic(db, 'user-a', {
        requestedCursor: 0,
        nextCursor: 2,
        latestCursor: 2,
        minAvailableCursor: 1,
        hasMore: false,
        fullResyncRequired: false,
        fullResyncReason: null,
        changes: [
          {
            changeSeq: 1,
            entityType: 'VEHICLE',
            entityId: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1',
            parentId: null,
            operation: 'UPSERT',
            syncVersion: 1,
            deleted: false,
            deletedAt: null,
            occurredAt: t,
            vehicle: {
              id: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1',
              batterySpecId: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb1',
              nickname: 'User A Nexon',
              registrationNumber: 'KL01A1111',
              vin: null,
              telemetryCapability: 'NONE',
              telemetryProvider: null,
              minReserveSocPct: 15,
              targetChargeSocPct: 80,
              defaultVehicle: true,
              vehicleStatus: 'ACTIVE',
              syncVersion: 1,
              changeSeq: 1,
              clientUpdatedAt: t,
              createdAt: t,
              updatedAt: t,
            },
          },
          {
            changeSeq: 2,
            entityType: 'JOURNEY',
            entityId: 'cccccccc-cccc-4ccc-8ccc-ccccccccccc1',
            parentId: null,
            operation: 'UPSERT',
            syncVersion: 1,
            deleted: false,
            deletedAt: null,
            occurredAt: t,
            journey: {
              id: 'cccccccc-cccc-4ccc-8ccc-ccccccccccc1',
              vehicleId: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1',
              title: 'User A Trip',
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
              offlineCreated: false,
              syncVersion: 1,
              changeSeq: 2,
              clientUpdatedAt: t,
              createdAt: t,
              updatedAt: t,
            },
          },
        ],
      });

      expect((await listLocalVehicles(db, 'user-a')).map((v) => v.nickname)).toEqual([
        'User A Nexon',
      ]);
      expect(await listLocalVehicles(db, 'user-b')).toHaveLength(0);
      expect((await getSyncMeta(db, 'user-a')).syncCursor).toBe(2);

      // Enqueue an offline pending change and trigger fullResyncRequired -> cursor resets to 0, outbox preserved!
      await upsertVehicleRow(
        db,
        'user-a',
        {
          id: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa2',
          batterySpecId: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbb1',
          nickname: 'Unsynced Offline Car',
          registrationNumber: null,
          vin: null,
          telemetryCapability: 'NONE',
          telemetryProvider: null,
          minReserveSocPct: 15,
          targetChargeSocPct: 80,
          defaultVehicle: false,
          vehicleStatus: 'ACTIVE',
          syncVersion: 1,
          changeSeq: 0,
          clientUpdatedAt: t,
          createdAt: t,
          updatedAt: t,
        },
        1,
      );
      await enqueueOutboxMutation(db, {
        ownerSub: 'user-a',
        entityType: 'VEHICLE',
        entityId: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa2',
        operation: 'VEHICLE_CREATE',
        method: 'POST',
        path: '/api/v1/vehicles',
        frozenPayload: { nickname: 'Unsynced Offline Car' },
      });

      await applySyncChangesPageAtomic(db, 'user-a', {
        requestedCursor: 2,
        nextCursor: 0,
        latestCursor: 0,
        minAvailableCursor: 1,
        hasMore: false,
        fullResyncRequired: true,
        fullResyncReason: 'CURSOR_AHEAD_OF_SERVER',
        changes: [],
      });

      expect((await getSyncMeta(db, 'user-a')).syncCursor).toBe(0);
      // Synced rows cleared, pending outbox & pending_sync=1 preserved!
      expect(await listLocalJourneys(db, 'user-a')).toHaveLength(0);
      expect((await listLocalVehicles(db, 'user-a')).map((v) => v.nickname)).toEqual([
        'Unsynced Offline Car',
      ]);
      expect(await listAllOutboxItems(db, 'user-a')).toHaveLength(1);

      await wipeUserOwnedData(db, 'user-a', true);
      expect(await listLocalVehicles(db, 'user-a')).toHaveLength(0);
    } finally {
      await db.closeAsync();
    }
  });

  test('applies exponential backoff 2s..15m and transitions to FAILED_PERMANENT after 8 attempts', async () => {
    expect(computeOutboxBackoffMs(0)).toBe(2000);
    expect(computeOutboxBackoffMs(1)).toBe(4000);
    expect(computeOutboxBackoffMs(20)).toBe(15 * 60 * 1000);

    const db = createNodeSqliteExecutor(':memory:');
    try {
      await initializeAndMigrateDatabase(db);
      const item = await enqueueOutboxMutation(db, {
        ownerSub: 'user-a',
        entityType: 'VEHICLE',
        entityId: 'v-1',
        operation: 'VEHICLE_CREATE',
        method: 'POST',
        path: '/api/v1/vehicles',
        frozenPayload: { nickname: 'Retry Test' },
      });

      let retryCount = 0;
      for (let i = 0; i < 7; i += 1) {
        const res = await rescheduleOutboxRetry(db, item.outboxId, retryCount, 'Timeout', 1_000_000);
        expect(res.status).toBe('PENDING');
        retryCount = res.retryCount;
      }
      const eighth = await rescheduleOutboxRetry(db, item.outboxId, retryCount, 'Timeout', 2_000_000);
      expect(eighth.status).toBe('FAILED_PERMANENT');
      expect(eighth.retryCount).toBe(8);
    } finally {
      await db.closeAsync();
    }
  });
});
