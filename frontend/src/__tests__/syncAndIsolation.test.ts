import NetInfo from '@react-native-community/netinfo';
import {
  getJourneyDraft,
  initializeAndMigrateDatabase,
  listAllOutboxItems,
  listAnonymousJourneyDrafts,
  listLocalJourneys,
  listLocalRoutesForJourney,
  listLocalVehicles,
  listOpenSyncConflicts,
  saveJourneyDraft,
} from '../data/local';
import { registerAuthTokenBridge } from '../services/api/client';
import {
  createJourneyOfflineFirst,
  createVehicleOfflineFirst,
  eraseAccountOnServerAndDevice,
  promoteDraftToJourney,
  resolveConflictAcceptServer,
  resolveConflictOverwriteWithLocal,
  runFullSyncCycle,
  updateVehicleOfflineFirst,
} from '../services/sync';
import { createNodeSqliteExecutor } from '../testHelpers/nodeSqliteExecutor';

describe('Stages 6 & 7 Sync Engine, Conflict Resolution, Draft Promotion & Account Isolation', () => {
  const originalFetch = global.fetch;

  beforeEach(() => {
    jest.resetAllMocks();
    (NetInfo.fetch as jest.Mock).mockResolvedValue({
      isConnected: true,
      isInternetReachable: true,
      type: 'wifi',
    });
    registerAuthTokenBridge({
      getAccessToken: async () => 'valid-token',
      refreshAccessToken: async () => 'refreshed-token',
    });
  });

  afterAll(() => {
    global.fetch = originalFetch;
  });

  test('offline vehicle + journey creation -> reconnect flushes outbox (idempotent replay safe) and pulls incremental changes', async () => {
    const db = createNodeSqliteExecutor(':memory:');
    try {
      await initializeAndMigrateDatabase(db);
      const specId = '11111111-1111-4111-8111-111111111111';

      // Offline: enqueue Vehicle + Journey (targetBelowReserveWarning preserved non-mutating!)
      const v = await createVehicleOfflineFirst(db, 'user-a', {
        batterySpecId: specId,
        nickname: 'Nexon EV Max',
        minReserveSocPct: 15,
        defaultVehicle: true,
      });
      const { journey, route } = await createJourneyOfflineFirst(db, 'user-a', {
        vehicleId: v.id,
        vehicleMinReserveSocPct: 15,
        title: 'Kochi Munnar Offline',
        originName: 'Kochi',
        originLatitude: 9.93,
        originLongitude: 76.26,
        destinationName: 'Munnar',
        destinationLatitude: 10.08,
        destinationLongitude: 77.05,
        initialSocPct: 80,
        targetArrivalSocPct: 10, // Below 15% reserve!
        waypointsSummary: {
          schemaVersion: 1,
          waypoints: [
            { sequence: 0, type: 'ORIGIN', latitude: 9.93, longitude: 76.26, name: 'Kochi' },
            { sequence: 1, type: 'CHARGING_STOP', latitude: 10.02, longitude: 76.31, chargeDurationMinutes: 20 },
            { sequence: 2, type: 'DESTINATION', latitude: 10.08, longitude: 77.05, name: 'Munnar' },
          ],
        },
      });
      expect(journey.targetArrivalSocPct).toBe(10);
      expect(journey.targetBelowReserveWarning).toBe(true);
      expect(await listAllOutboxItems(db, 'user-a')).toHaveLength(3); // vehicle + journey + route

      // Simulate reconnect with Idempotent-Replay on vehicle create + paginated pull
      const t = '2026-12-08T10:15:00Z';
      const mockFetch = jest
        .fn()
        // 1. POST /vehicles -> Idempotent-Replay 200
        .mockResolvedValueOnce(
          new Response(JSON.stringify({ ...v, syncVersion: 1, changeSeq: 2, updatedAt: t }), {
            status: 200,
            headers: { 'Idempotent-Replay': 'true' },
          }),
        )
        // 2. POST /journeys -> 201 Created
        .mockResolvedValueOnce(
          new Response(JSON.stringify({ ...journey, syncVersion: 1, changeSeq: 3, updatedAt: t }), {
            status: 201,
          }),
        )
        // 3. POST /journeys/:id/routes -> 201 Created
        .mockResolvedValueOnce(
          new Response(
            JSON.stringify({
              id: route!.id,
              journeyId: journey.id,
              routeVersion: 1,
              routeSource: 'MANUAL',
              totalDistanceKm: 130,
              estimatedDurationMinutes: 210,
              estimatedEnergyKwh: 22.5,
              estimatedArrivalSocPct: 10,
              predictedChargingStops: 1,
              encodedPolyline: null,
              waypointsSummary: null,
              confidenceLevel: 'MEDIUM',
              selected: true,
              syncVersion: 1,
              changeSeq: 4,
              clientUpdatedAt: t,
              createdAt: t,
              updatedAt: t,
            }),
            { status: 201 },
          ),
        )
        // 4. GET /sync/changes?cursor=0 -> already caught up to 4
        .mockResolvedValueOnce(
          new Response(
            JSON.stringify({
              requestedCursor: 0,
              nextCursor: 4,
              latestCursor: 4,
              minAvailableCursor: 1,
              hasMore: false,
              fullResyncRequired: false,
              fullResyncReason: null,
              changes: [],
            }),
            { status: 200 },
          ),
        );
      global.fetch = mockFetch as unknown as typeof fetch;

      const summary = await runFullSyncCycle(db, 'user-a');
      expect(summary.stoppedReason).toBe('completed');
      expect(summary.flushedCount).toBe(3);
      expect(summary.latestCursor).toBe(4);
      expect(await listAllOutboxItems(db, 'user-a')).toHaveLength(0);
      expect(await listLocalVehicles(db, 'user-a')).toHaveLength(1);
      expect(await listLocalJourneys(db, 'user-a')).toHaveLength(1);
      expect(await listLocalRoutesForJourney(db, 'user-a', journey.id)).toHaveLength(1);
    } finally {
      await db.closeAsync();
    }
  });

  test('detects 409 sync-version-conflict and resolves via Accept Server or Keep Local Overwrite', async () => {
    const db = createNodeSqliteExecutor(':memory:');
    try {
      await initializeAndMigrateDatabase(db);
      const t = '2026-12-08T10:20:00Z';
      const vehicleId = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa9';
      const baseVehicle = {
        id: vehicleId,
        batterySpecId: '11111111-1111-4111-8111-111111111111',
        nickname: 'Server Original',
        registrationNumber: null,
        vin: null,
        telemetryCapability: 'NONE' as const,
        telemetryProvider: null,
        minReserveSocPct: 15,
        targetChargeSocPct: 80,
        defaultVehicle: true,
        vehicleStatus: 'ACTIVE' as const,
        syncVersion: 1,
        changeSeq: 1,
        clientUpdatedAt: t,
        createdAt: t,
        updatedAt: t,
      };
      await updateVehicleOfflineFirst(db, 'user-a', baseVehicle, { nickname: 'Local Edit' });

      const serverNewer = { ...baseVehicle, nickname: 'Server Edit', syncVersion: 3, changeSeq: 5 };
      global.fetch = jest
        .fn()
        .mockResolvedValueOnce(
          new Response(
            JSON.stringify({
              type: 'https://evora.app/problems/sync-version-conflict',
              title: 'Sync version conflict',
              status: 409,
              detail: 'Expected syncVersion 1 but server is at 3',
              resourceType: 'VEHICLE',
              expectedSyncVersion: 1,
              currentSyncVersion: 3,
              record: serverNewer,
            }),
            { status: 409 },
          ),
        )
        .mockResolvedValueOnce(
          new Response(
            JSON.stringify({
              requestedCursor: 0,
              nextCursor: 5,
              latestCursor: 5,
              minAvailableCursor: 1,
              hasMore: false,
              fullResyncRequired: false,
              fullResyncReason: null,
              changes: [],
            }),
            { status: 200 },
          ),
        ) as unknown as typeof fetch;

      const summary = await runFullSyncCycle(db, 'user-a');
      expect(summary.conflictCount).toBe(1);
      const conflicts = await listOpenSyncConflicts(db, 'user-a');
      expect(conflicts).toHaveLength(1);
      expect(conflicts[0].currentSyncVersion).toBe(3);

      // Test Keep Mine (Overwrite) -> re-queues PATCH with expectedSyncVersion=3
      await resolveConflictOverwriteWithLocal(db, 'user-a', conflicts[0]);
      expect(await listOpenSyncConflicts(db, 'user-a')).toHaveLength(0);
      const requeued = await listAllOutboxItems(db, 'user-a');
      const activePatch = requeued.find((r) => r.status === 'PENDING');
      expect(activePatch?.expectedSyncVersion).toBe(3);

      // Test Accept Server workflow separately
      const serverWinConflict = await resolveConflictAcceptServer(db, 'user-a', {
        ...conflicts[0],
        conflictId: 'dummy-unused',
      });
      expect(serverWinConflict).toBeUndefined();
      const vehicles = await listLocalVehicles(db, 'user-a');
      expect(vehicles[0].nickname).toBe('Server Edit');
    } finally {
      await db.closeAsync();
    }
  });

  test('promotes anonymous guest draft only after user vehicle selected and deletes draft only on success', async () => {
    const db = createNodeSqliteExecutor(':memory:');
    try {
      await initializeAndMigrateDatabase(db);
      const draft = await saveJourneyDraft(db, {
        ownerSub: 'ANONYMOUS_DRAFT',
        title: 'Guest Roadtrip',
        vehicleId: null,
        specId: null,
        originName: 'Kochi',
        originLatitude: 9.93,
        originLongitude: 76.26,
        destinationName: 'Thrissur',
        destinationLatitude: 10.52,
        destinationLongitude: 76.21,
        initialSocPct: 90,
        targetArrivalSocPct: 25,
        waypointsSummaryJson: null,
      });

      const v = await createVehicleOfflineFirst(db, 'user-a', {
        batterySpecId: '11111111-1111-4111-8111-111111111111',
        nickname: 'User A Vehicle',
      });

      // Cannot promote as anonymous
      await expect(promoteDraftToJourney(db, 'ANONYMOUS_DRAFT', draft.draftId, v)).rejects.toThrow(
        /Sign in is required/,
      );
      expect(await getJourneyDraft(db, draft.draftId)).not.toBeNull();

      // Promote with user-a & vehicle -> draft deleted and journey queued in user-a namespace
      const promoted = await promoteDraftToJourney(db, 'user-a', draft.draftId, v);
      expect(promoted.journey.vehicleId).toBe(v.id);
      expect(await getJourneyDraft(db, draft.draftId)).toBeNull();
      expect(await listAnonymousJourneyDrafts(db)).toHaveLength(0);
      expect(await listLocalJourneys(db, 'user-a')).toHaveLength(1);
    } finally {
      await db.closeAsync();
    }
  });

  test('enforces EVORA data first on account deletion and aborts Keycloak delete on backend failure', async () => {
    const db = createNodeSqliteExecutor(':memory:');
    try {
      await initializeAndMigrateDatabase(db);
      await createVehicleOfflineFirst(db, 'user-a', {
        batterySpecId: '11111111-1111-4111-8111-111111111111',
        nickname: 'User A Car',
      });

      const kcSpy = jest.fn(async () => ({ refreshRejected: true }));
      global.fetch = jest.fn(async () =>
        new Response(JSON.stringify({ title: 'Internal error', detail: 'DB error' }), { status: 500 }),
      ) as unknown as typeof fetch;

      await expect(eraseAccountOnServerAndDevice(db, 'user-a', kcSpy)).rejects.toThrow();
      expect(kcSpy).not.toHaveBeenCalled();
      expect(await listLocalVehicles(db, 'user-a')).toHaveLength(1);

      // Now backend succeeds -> Keycloak called & local SQLite wiped
      global.fetch = jest.fn(async () =>
        new Response(
          JSON.stringify({
            evoraDataDeleted: true,
            deletedAt: '2026-12-08T10:30:00Z',
            identityAccountDeleted: false,
            identityAccountAction: 'delete_account',
          }),
          { status: 200 },
        ),
      ) as unknown as typeof fetch;

      const res = await eraseAccountOnServerAndDevice(db, 'user-a', kcSpy);
      expect(res.serverDeleted).toBe(true);
      expect(res.refreshRejected).toBe(true);
      expect(kcSpy).toHaveBeenCalledTimes(1);
      expect(await listLocalVehicles(db, 'user-a')).toHaveLength(0);
    } finally {
      await db.closeAsync();
    }
  });
});
