import NetInfo from '@react-native-community/netinfo';
import { apiRequest, fetchHealth, registerAuthTokenBridge } from '../services/api/client';
import { EvoraApiError, sanitizeForLog } from '../services/api/errors';
import { HealthResponseSchema, WaypointsSummaryV1Schema } from '../services/api/schemas';

describe('API client, error mapping & Waypoint v1 validator', () => {
  const originalFetch = global.fetch;

  beforeEach(() => {
    jest.resetAllMocks();
    (NetInfo.fetch as jest.Mock).mockResolvedValue({
      isConnected: true,
      isInternetReachable: true,
      type: 'wifi',
    });
    registerAuthTokenBridge(null);
  });

  afterAll(() => {
    global.fetch = originalFetch;
  });

  test('health GET never sends Authorization header even if auth bridge is registered', async () => {
    registerAuthTokenBridge({
      getAccessToken: jest.fn(async () => 'secret-jwt-token'),
      refreshAccessToken: jest.fn(async () => 'refreshed'),
    });

    const mockFetch = jest.fn(async () =>
      new Response(JSON.stringify({ status: 'UP', application: 'EVORA Backend' }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
    global.fetch = mockFetch as unknown as typeof fetch;

    const health = await fetchHealth();
    expect(health).toEqual({ status: 'UP', application: 'EVORA Backend' });
    const fetchInit = (mockFetch.mock.calls as unknown[][])[0]?.[1] as RequestInit;
    expect((fetchInit.headers as Record<string, string>).Authorization).toBeUndefined();
  });

  test('throws NETWORK_OFFLINE immediately without network IO when NetInfo reports disconnected', async () => {
    (NetInfo.fetch as jest.Mock).mockResolvedValue({ isConnected: false, isInternetReachable: false });
    const mockFetch = jest.fn();
    global.fetch = mockFetch as unknown as typeof fetch;

    await expect(fetchHealth()).rejects.toMatchObject({
      apiError: { kind: 'NETWORK_OFFLINE', retryable: false },
    });
    expect(mockFetch).not.toHaveBeenCalled();
  });

  test('throws CONTRACT_MISMATCH on invalid JSON payload', async () => {
    global.fetch = jest.fn(async () =>
      new Response(JSON.stringify({ status: 123 }), { status: 200 }),
    ) as unknown as typeof fetch;

    try {
      await fetchHealth();
      fail('Expected EvoraApiError');
    } catch (e) {
      expect(e).toBeInstanceOf(EvoraApiError);
      expect((e as EvoraApiError).apiError.kind).toBe('CONTRACT_MISMATCH');
    }
  });

  test('normalizes 409 sync-version-conflict ProblemDetail and handles 401 refresh', async () => {
    const refreshMock = jest.fn(async () => 'new-access-token');
    const getTokenMock = jest.fn(async () => 'expired-token');
    registerAuthTokenBridge({
      getAccessToken: getTokenMock,
      refreshAccessToken: refreshMock,
    });

    const mockFetch = jest
      .fn()
      .mockResolvedValueOnce(new Response(JSON.stringify({ title: 'Unauthorized' }), { status: 401 }))
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            type: 'https://evora.app/problems/sync-version-conflict',
            title: 'Sync version conflict',
            status: 409,
            detail: 'Resource modified on server',
            resourceType: 'VEHICLE',
            expectedSyncVersion: 1,
            currentSyncVersion: 2,
            record: { id: 'v1', nickname: 'Server Nexon' },
          }),
          { status: 409 },
        ),
      );
    global.fetch = mockFetch as unknown as typeof fetch;

    await expect(
      apiRequest({
        method: 'PATCH',
        path: '/api/v1/vehicles/v1',
        body: { expectedSyncVersion: 1, nickname: 'Local' },
        schema: HealthResponseSchema,
        auth: 'required',
      }),
    ).rejects.toMatchObject({
      apiError: {
        kind: 'CONFLICT_SYNC_VERSION',
        conflict: {
          resourceType: 'VEHICLE',
          expectedSyncVersion: 1,
          currentSyncVersion: 2,
        },
      },
    });
    expect(refreshMock).toHaveBeenCalledTimes(1);
    expect(mockFetch).toHaveBeenCalledTimes(2);
  });

  test('validates WaypointsSummaryV1 strictly matching backend rules', () => {
    const valid = WaypointsSummaryV1Schema.safeParse({
      schemaVersion: 1,
      waypoints: [
        { sequence: 0, type: 'ORIGIN', latitude: 9.93, longitude: 76.26, name: 'Kochi' },
        { sequence: 1, type: 'CHARGING_STOP', latitude: 10.02, longitude: 76.31, socPct: 80, chargeDurationMinutes: 25 },
        { sequence: 2, type: 'DESTINATION', latitude: 10.08, longitude: 77.05, name: 'Munnar' },
      ],
    });
    expect(valid.success).toBe(true);

    const wrongEnds = WaypointsSummaryV1Schema.safeParse({
      schemaVersion: 1,
      waypoints: [
        { sequence: 0, type: 'WAYPOINT', latitude: 9.93, longitude: 76.26 },
        { sequence: 1, type: 'DESTINATION', latitude: 10.08, longitude: 77.05 },
      ],
    });
    expect(wrongEnds.success).toBe(false);

    const nonIncreasing = WaypointsSummaryV1Schema.safeParse({
      schemaVersion: 1,
      waypoints: [
        { sequence: 1, type: 'ORIGIN', latitude: 9.93, longitude: 76.26 },
        { sequence: 1, type: 'DESTINATION', latitude: 10.08, longitude: 77.05 },
      ],
    });
    expect(nonIncreasing.success).toBe(false);
  });

  test('sanitizeForLog strips bearer headers and tokens', () => {
    const clean = sanitizeForLog('Authorization: Bearer eyJhbGciOi.eyJzdWIi.sig123 failed');
    expect(clean).not.toContain('eyJhbGciOi');
    expect(clean).toContain('[REDACTED]');
  });
});
