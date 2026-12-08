import NetInfo from '@react-native-community/netinfo';
import { z, type ZodType } from 'zod';
import { APP_CONSTANTS, getApiBaseUrl } from './config';
import { EvoraApiError, sanitizeForLog } from './errors';
import {
  BatterySpecResponseSchema,
  HealthResponseSchema,
  ProblemDetailSchema,
  StationResponseSchema,
  StationSearchResponseSchema,
  type BatterySpecResponse,
  type HealthResponse,
  type StationResponse,
  type StationSearchResponse,
} from './schemas';

export interface AuthTokenBridge {
  getAccessToken: () => Promise<string | null>;
  refreshAccessToken: () => Promise<string | null>;
  onAccountDeleted?: () => void;
}

let tokenBridge: AuthTokenBridge | null = null;

export function registerAuthTokenBridge(bridge: AuthTokenBridge | null): void {
  tokenBridge = bridge;
}

export interface RequestOptions<T> {
  method: 'GET' | 'POST' | 'PATCH' | 'DELETE';
  path: string;
  body?: unknown;
  query?: Record<string, string | number | boolean | undefined | null>;
  schema?: ZodType<T>;
  auth: 'none' | 'required';
  timeoutMs?: number;
}

export interface ApiResult<T> {
  data: T;
  status: number;
  idempotentReplay: boolean;
}

function buildUrl(
  path: string,
  query?: Record<string, string | number | boolean | undefined | null>,
): string {
  const base = getApiBaseUrl();
  const normalizedPath = path.startsWith('/') ? path : `/${path}`;
  if (!query) return `${base}${normalizedPath}`;
  const params = new URLSearchParams();
  for (const [k, v] of Object.entries(query)) {
    if (v !== undefined && v !== null && String(v).length > 0) {
      params.append(k, String(v));
    }
  }
  const qs = params.toString();
  return qs.length > 0 ? `${base}${normalizedPath}?${qs}` : `${base}${normalizedPath}`;
}

async function parseErrorResponse(res: Response): Promise<EvoraApiError> {
  let raw: unknown = null;
  try {
    const text = await res.text();
    if (text.trim().length > 0) {
      raw = JSON.parse(text);
    }
  } catch {
    // Non-JSON error body
  }

  const parsedProblem = ProblemDetailSchema.safeParse(raw);
  const problem = parsedProblem.success ? parsedProblem.data : null;
  const detail = problem?.detail || problem?.title || `HTTP ${res.status}`;
  const typeUri = problem?.type || '';

  if (res.status === 401) {
    return new EvoraApiError({
      kind: 'UNAUTHORIZED',
      status: 401,
      message: detail || 'Authentication required. Please sign in again.',
      retryable: false,
    });
  }

  if (res.status === 403) {
    if (problem?.title === 'Account deleted' || /deleted/i.test(detail)) {
      tokenBridge?.onAccountDeleted?.();
      return new EvoraApiError({
        kind: 'FORBIDDEN_ACCOUNT_DELETED',
        status: 403,
        message: detail || 'Account data has been deleted.',
        retryable: false,
      });
    }
    return new EvoraApiError({
      kind: 'FORBIDDEN',
      status: 403,
      message: detail,
      retryable: false,
    });
  }

  if (res.status === 404) {
    return new EvoraApiError({
      kind: 'NOT_FOUND',
      status: 404,
      message: detail,
      retryable: false,
    });
  }

  if (res.status === 410 || typeUri.endsWith('/resource-deleted')) {
    return new EvoraApiError({
      kind: 'GONE_RESOURCE_DELETED',
      status: 410,
      message: detail,
      retryable: false,
    });
  }

  if (res.status === 409) {
    if (typeUri.endsWith('/sync-version-conflict')) {
      return new EvoraApiError({
        kind: 'CONFLICT_SYNC_VERSION',
        status: 409,
        message: detail,
        conflict: {
          resourceType: String(problem?.resourceType ?? 'UNKNOWN'),
          expectedSyncVersion: Number(problem?.expectedSyncVersion ?? 0),
          currentSyncVersion: Number(problem?.currentSyncVersion ?? 0),
          record:
            problem?.record && typeof problem.record === 'object'
              ? problem.record
              : null,
        },
        retryable: false,
      });
    }
    return new EvoraApiError({
      kind: 'CONFLICT_IDEMPOTENCY',
      status: 409,
      message: detail,
      retryable: false,
    });
  }

  if (res.status === 400 || res.status === 422) {
    return new EvoraApiError({
      kind: 'VALIDATION_ERROR',
      status: res.status,
      message: detail,
      errors: problem?.errors ?? [],
      retryable: false,
    });
  }

  if (res.status === 429) {
    const retryAfterHeader = res.headers.get('Retry-After');
    const retryAfterSeconds = Math.max(1, Number.parseInt(retryAfterHeader ?? '15', 10) || 15);
    return new EvoraApiError({
      kind: 'RATE_LIMITED',
      status: 429,
      message: detail,
      retryAfterSeconds,
      retryable: true,
    });
  }

  return new EvoraApiError({
    kind: 'SERVER_ERROR',
    status: res.status,
    message: detail,
    retryable: res.status >= 500,
  });
}

async function performFetch<T>(
  opts: RequestOptions<T>,
  bearerToken: string | null,
): Promise<{ res: Response }> {
  const url = buildUrl(opts.path, opts.query);
  const timeoutMs =
    opts.timeoutMs ??
    (opts.method === 'GET' ? APP_CONSTANTS.getTimeoutMs : APP_CONSTANTS.writeTimeoutMs);

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);

  const headers: Record<string, string> = {
    Accept: 'application/json, application/problem+json',
    'X-Client-Version': APP_CONSTANTS.clientVersion,
  };
  if (opts.body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  // Strict A0-1 boundary: never attach Authorization headers to public catalogue routes
  if (opts.auth === 'required' && bearerToken) {
    headers.Authorization = `Bearer ${bearerToken}`;
  }

  try {
    const res = await fetch(url, {
      method: opts.method,
      headers,
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
      signal: controller.signal,
    });
    return { res };
  } catch (err) {
    if (err instanceof Error && err.name === 'AbortError') {
      throw new EvoraApiError({
        kind: 'TIMEOUT',
        message: `Request timed out after ${Math.round(timeoutMs / 1000)}s.`,
        timeoutMs,
        retryable: true,
      });
    }
    const msg = err instanceof Error ? sanitizeForLog(err.message) : 'Network transport error';
    throw new EvoraApiError({
      kind: 'NETWORK_TRANSPORT_ERROR',
      message: msg,
      retryable: true,
    });
  } finally {
    clearTimeout(timer);
  }
}

export async function apiRequest<T>(opts: RequestOptions<T>): Promise<ApiResult<T>> {
  // Fail fast only when NetInfo explicitly confirms device is offline
  const netState = await NetInfo.fetch();
  if (netState.isConnected === false) {
    throw new EvoraApiError({
      kind: 'NETWORK_OFFLINE',
      message: 'Device is offline.',
      retryable: false,
    });
  }

  let bearerToken: string | null = null;
  if (opts.auth === 'required') {
    if (!tokenBridge) {
      throw new EvoraApiError({
        kind: 'UNAUTHORIZED',
        status: 401,
        message: 'No authenticated session is active.',
        retryable: false,
      });
    }
    bearerToken = await tokenBridge.getAccessToken();
    if (!bearerToken) {
      throw new EvoraApiError({
        kind: 'UNAUTHORIZED',
        status: 401,
        message: 'Sign in is required to perform this action.',
        retryable: false,
      });
    }
  }

  let { res } = await performFetch(opts, bearerToken);

  // Single-flight token refresh recovery on 401 before failing
  if (res.status === 401 && opts.auth === 'required' && tokenBridge) {
    const refreshed = await tokenBridge.refreshAccessToken();
    if (refreshed) {
      ({ res } = await performFetch(opts, refreshed));
    }
  }

  if (!res.ok) {
    throw await parseErrorResponse(res);
  }

  const idempotentReplay =
    res.headers.get('Idempotent-Replay')?.toLowerCase() === 'true';

  if (res.status === 204 || !opts.schema) {
    return {
      data: undefined as unknown as T,
      status: res.status,
      idempotentReplay,
    };
  }

  let json: unknown;
  try {
    json = await res.json();
  } catch (err) {
    throw new EvoraApiError({
      kind: 'CONTRACT_MISMATCH',
      message: 'Server response was not valid JSON.',
      details: err instanceof Error ? err.message : 'JSON parse error',
      retryable: false,
    });
  }

  const validated = opts.schema.safeParse(json);
  if (!validated.success) {
    const issues = validated.error.issues
      .slice(0, 5)
      .map((i) => `${i.path.join('.') || '<root>'}: ${i.message}`)
      .join('; ');
    throw new EvoraApiError({
      kind: 'CONTRACT_MISMATCH',
      message: 'Server response did not match the expected EVORA API contract.',
      details: issues,
      retryable: false,
    });
  }

  return {
    data: validated.data,
    status: res.status,
    idempotentReplay,
  };
}

// --- Public Unauthenticated API Modules (Stage 3 Foundation) ---

export async function fetchHealth(): Promise<HealthResponse> {
  const result = await apiRequest({
    method: 'GET',
    path: '/api/v1/health',
    schema: HealthResponseSchema,
    auth: 'none',
  });
  return result.data;
}

export async function fetchBatterySpecs(params?: {
  category?: string;
  make?: string;
  model?: string;
}): Promise<BatterySpecResponse[]> {
  const result = await apiRequest({
    method: 'GET',
    path: '/api/v1/battery-specs',
    query: params,
    schema: z.array(BatterySpecResponseSchema),
    auth: 'none',
  });
  return result.data;
}

export async function fetchBatterySpecById(specId: string): Promise<BatterySpecResponse> {
  const result = await apiRequest({
    method: 'GET',
    path: `/api/v1/battery-specs/${specId}`,
    schema: BatterySpecResponseSchema,
    auth: 'none',
  });
  return result.data;
}

export async function searchStations(params: {
  minLat: number;
  maxLat: number;
  minLon: number;
  maxLon: number;
  connectorType?: string | null;
  minPowerKw?: number | null;
  limit?: number;
}): Promise<StationSearchResponse> {
  const result = await apiRequest({
    method: 'GET',
    path: '/api/v1/stations',
    query: {
      minLat: params.minLat,
      maxLat: params.maxLat,
      minLon: params.minLon,
      maxLon: params.maxLon,
      connectorType: params.connectorType ?? undefined,
      minPowerKw: params.minPowerKw ?? undefined,
      limit: params.limit ?? 50,
    },
    schema: StationSearchResponseSchema,
    auth: 'none',
  });
  return result.data;
}

export async function fetchStationById(stationId: string): Promise<StationResponse> {
  const result = await apiRequest({
    method: 'GET',
    path: `/api/v1/stations/${stationId}`,
    schema: StationResponseSchema,
    auth: 'none',
  });
  return result.data;
}
