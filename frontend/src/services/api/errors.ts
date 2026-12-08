export interface ValidationFieldError {
  field: string;
  message: string;
}

export interface SyncVersionConflictData {
  resourceType: string;
  expectedSyncVersion: number;
  currentSyncVersion: number;
  record: Record<string, unknown> | null;
}

export type ApiError =
  | {
      kind: 'NETWORK_OFFLINE';
      message: string;
      retryable: false;
    }
  | {
      kind: 'NETWORK_TRANSPORT_ERROR';
      message: string;
      retryable: true;
    }
  | {
      kind: 'TIMEOUT';
      message: string;
      timeoutMs: number;
      retryable: true;
    }
  | {
      kind: 'VALIDATION_ERROR';
      status: number;
      message: string;
      errors: ValidationFieldError[];
      retryable: false;
    }
  | {
      kind: 'UNAUTHORIZED';
      status: 401;
      message: string;
      retryable: false;
    }
  | {
      kind: 'FORBIDDEN_ACCOUNT_DELETED';
      status: 403;
      message: string;
      retryable: false;
    }
  | {
      kind: 'FORBIDDEN';
      status: 403;
      message: string;
      retryable: false;
    }
  | {
      kind: 'NOT_FOUND';
      status: 404;
      message: string;
      retryable: false;
    }
  | {
      kind: 'CONFLICT_SYNC_VERSION';
      status: 409;
      message: string;
      conflict: SyncVersionConflictData;
      retryable: false;
    }
  | {
      kind: 'CONFLICT_IDEMPOTENCY';
      status: 409;
      message: string;
      retryable: false;
    }
  | {
      kind: 'GONE_RESOURCE_DELETED';
      status: 410;
      message: string;
      retryable: false;
    }
  | {
      kind: 'RATE_LIMITED';
      status: 429;
      message: string;
      retryAfterSeconds: number;
      retryable: true;
    }
  | {
      kind: 'SERVER_ERROR';
      status: number;
      message: string;
      retryable: boolean;
    }
  | {
      kind: 'CONTRACT_MISMATCH';
      message: string;
      details: string;
      retryable: false;
    };

export class EvoraApiError extends Error {
  readonly apiError: ApiError;

  constructor(apiError: ApiError) {
    super(apiError.message);
    this.name = 'EvoraApiError';
    this.apiError = apiError;
  }
}

export function isEvoraApiError(err: unknown): err is EvoraApiError {
  return err instanceof EvoraApiError;
}

/**
 * Redacts authorization headers, JWT tokens, and sensitive query parameters before logging.
 */
export function sanitizeForLog(input: string): string {
  return input
    .replace(/Bearer\s+[A-Za-z0-9\-._~+/]+=*/gi, 'Bearer [REDACTED]')
    .replace(/(eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]+)/g, '[JWT_REDACTED]')
    .replace(/(refresh_token|access_token|id_token|code_verifier)=[^&\s]+/gi, '$1=[REDACTED]');
}
