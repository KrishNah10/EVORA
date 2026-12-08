import { APP_CONSTANTS } from '../../../services/api/config';
import type {
  DatabaseExecutor,
  OutboxOperation,
  OutboxStatus,
  SyncConflictRow,
  SyncOutboxRow,
} from '../types';
import { generateUuidV4 } from '../uuid';

function mapOutboxRow(r: Record<string, unknown>): SyncOutboxRow {
  return {
    outboxId: String(r.outbox_id),
    ownerSub: String(r.owner_sub),
    entityType: String(r.entity_type),
    entityId: String(r.entity_id),
    operation: r.operation as OutboxOperation,
    method: r.method as 'POST' | 'PATCH' | 'DELETE',
    path: String(r.path),
    frozenPayloadJson: (r.frozen_payload_json as string | null) ?? null,
    expectedSyncVersion:
      r.expected_sync_version !== null && r.expected_sync_version !== undefined
        ? Number(r.expected_sync_version)
        : null,
    idempotentCreateId: (r.idempotent_create_id as string | null) ?? null,
    retryCount: Number(r.retry_count),
    nextRetryAtMs: Number(r.next_retry_at_ms),
    status: r.status as OutboxStatus,
    lastError: (r.last_error as string | null) ?? null,
    createdAt: String(r.created_at),
    updatedAt: String(r.updated_at),
  };
}

function mapConflictRow(r: Record<string, unknown>): SyncConflictRow {
  return {
    conflictId: String(r.conflict_id),
    ownerSub: String(r.owner_sub),
    outboxId: (r.outbox_id as string | null) ?? null,
    entityType: String(r.entity_type),
    entityId: String(r.entity_id),
    expectedSyncVersion: Number(r.expected_sync_version),
    currentSyncVersion: Number(r.current_sync_version),
    localPayloadJson: String(r.local_payload_json),
    serverRecordJson: (r.server_record_json as string | null) ?? null,
    resolutionStatus: r.resolution_status as SyncConflictRow['resolutionStatus'],
    createdAt: String(r.created_at),
    resolvedAt: (r.resolved_at as string | null) ?? null,
  };
}

export function computeOutboxBackoffMs(retryCount: number): number {
  const exp = APP_CONSTANTS.outboxBaseBackoffMs * Math.pow(2, Math.max(0, retryCount));
  return Math.min(APP_CONSTANTS.outboxMaxBackoffMs, exp);
}

export async function enqueueOutboxMutation(
  db: DatabaseExecutor,
  input: {
    ownerSub: string;
    entityType: string;
    entityId: string;
    operation: OutboxOperation;
    method: 'POST' | 'PATCH' | 'DELETE';
    path: string;
    frozenPayload?: unknown;
    expectedSyncVersion?: number | null;
    idempotentCreateId?: string | null;
    outboxId?: string;
    nowIso?: string;
  },
): Promise<SyncOutboxRow> {
  const outboxId = input.outboxId ?? generateUuidV4();
  const now = input.nowIso ?? new Date().toISOString();
  const frozenPayloadJson =
    input.frozenPayload !== undefined && input.frozenPayload !== null
      ? JSON.stringify(input.frozenPayload)
      : null;

  await db.runAsync(
    `INSERT INTO sync_outbox (
      outbox_id, owner_sub, entity_type, entity_id, operation, method, path,
      frozen_payload_json, expected_sync_version, idempotent_create_id,
      retry_count, next_retry_at_ms, status, last_error, created_at, updated_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 'PENDING', NULL, ?, ?)`,
    [
      outboxId,
      input.ownerSub,
      input.entityType,
      input.entityId,
      input.operation,
      input.method,
      input.path,
      frozenPayloadJson,
      input.expectedSyncVersion ?? null,
      input.idempotentCreateId ?? null,
      now,
      now,
    ],
  );

  const created = await db.getFirstAsync<Record<string, unknown>>(
    `SELECT * FROM sync_outbox WHERE outbox_id = ?`,
    [outboxId],
  );
  if (!created) throw new Error(`Failed to read queued outbox row ${outboxId}`);
  return mapOutboxRow(created);
}

export async function recoverInFlightOutboxItems(
  db: DatabaseExecutor,
  ownerSub: string,
  nowIso: string = new Date().toISOString(),
): Promise<number> {
  const res = await db.runAsync(
    `UPDATE sync_outbox SET status = 'PENDING', updated_at = ? WHERE owner_sub = ? AND status = 'IN_FLIGHT'`,
    [nowIso, ownerSub],
  );
  return res.changes;
}

export async function listRunnableOutboxItems(
  db: DatabaseExecutor,
  ownerSub: string,
  nowMs: number = Date.now(),
): Promise<SyncOutboxRow[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM sync_outbox
     WHERE owner_sub = ? AND status = 'PENDING' AND next_retry_at_ms <= ?
     ORDER BY created_at ASC`,
    [ownerSub, nowMs],
  );
  return rows.map(mapOutboxRow);
}

export async function listAllOutboxItems(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<SyncOutboxRow[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM sync_outbox WHERE owner_sub = ? ORDER BY created_at ASC`,
    [ownerSub],
  );
  return rows.map(mapOutboxRow);
}

export async function countPendingOutboxItems(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<number> {
  const row = await db.getFirstAsync<{ cnt: number }>(
    `SELECT count(*) AS cnt FROM sync_outbox WHERE owner_sub = ? AND status IN ('PENDING', 'IN_FLIGHT')`,
    [ownerSub],
  );
  return row?.cnt ?? 0;
}

export async function markOutboxInFlight(
  db: DatabaseExecutor,
  outboxId: string,
  nowIso: string = new Date().toISOString(),
): Promise<void> {
  await db.runAsync(
    `UPDATE sync_outbox SET status = 'IN_FLIGHT', updated_at = ? WHERE outbox_id = ?`,
    [nowIso, outboxId],
  );
}

export async function completeOutboxItem(
  db: DatabaseExecutor,
  outboxId: string,
): Promise<void> {
  await db.runAsync(`DELETE FROM sync_outbox WHERE outbox_id = ?`, [outboxId]);
}

export async function rescheduleOutboxRetry(
  db: DatabaseExecutor,
  outboxId: string,
  currentRetryCount: number,
  errorMessage: string,
  nowMs: number = Date.now(),
): Promise<{ status: OutboxStatus; nextRetryAtMs: number; retryCount: number }> {
  const nextCount = currentRetryCount + 1;
  const nowIso = new Date(nowMs).toISOString();
  if (nextCount >= APP_CONSTANTS.outboxMaxRetries) {
    await db.runAsync(
      `UPDATE sync_outbox SET status = 'FAILED_PERMANENT', retry_count = ?, last_error = ?, updated_at = ? WHERE outbox_id = ?`,
      [nextCount, errorMessage, nowIso, outboxId],
    );
    return { status: 'FAILED_PERMANENT', nextRetryAtMs: nowMs, retryCount: nextCount };
  }
  const nextRetryAtMs = nowMs + computeOutboxBackoffMs(nextCount - 1);
  await db.runAsync(
    `UPDATE sync_outbox SET status = 'PENDING', retry_count = ?, next_retry_at_ms = ?, last_error = ?, updated_at = ? WHERE outbox_id = ?`,
    [nextCount, nextRetryAtMs, errorMessage, nowIso, outboxId],
  );
  return { status: 'PENDING', nextRetryAtMs, retryCount: nextCount };
}

export async function markOutboxFailedPermanent(
  db: DatabaseExecutor,
  outboxId: string,
  errorMessage: string,
  nowIso: string = new Date().toISOString(),
): Promise<void> {
  await db.runAsync(
    `UPDATE sync_outbox SET status = 'FAILED_PERMANENT', last_error = ?, updated_at = ? WHERE outbox_id = ?`,
    [errorMessage, nowIso, outboxId],
  );
}

export async function recordOutboxConflict(
  db: DatabaseExecutor,
  input: {
    ownerSub: string;
    outboxId: string;
    entityType: string;
    entityId: string;
    expectedSyncVersion: number;
    currentSyncVersion: number;
    localPayloadJson: string;
    serverRecordJson: string | null;
    errorMessage: string;
    nowIso?: string;
  },
): Promise<SyncConflictRow> {
  const now = input.nowIso ?? new Date().toISOString();
  const conflictId = generateUuidV4();

  await db.withExclusiveTransactionAsync(async (txn) => {
    await txn.runAsync(
      `UPDATE sync_outbox SET status = 'FAILED_CONFLICT', last_error = ?, updated_at = ? WHERE outbox_id = ?`,
      [input.errorMessage, now, input.outboxId],
    );
    await txn.runAsync(
      `INSERT INTO sync_conflicts (
        conflict_id, owner_sub, outbox_id, entity_type, entity_id,
        expected_sync_version, current_sync_version,
        local_payload_json, server_record_json, resolution_status, created_at
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?)`,
      [
        conflictId,
        input.ownerSub,
        input.outboxId,
        input.entityType,
        input.entityId,
        input.expectedSyncVersion,
        input.currentSyncVersion,
        input.localPayloadJson,
        input.serverRecordJson,
        now,
      ],
    );
  });

  const saved = await db.getFirstAsync<Record<string, unknown>>(
    `SELECT * FROM sync_conflicts WHERE conflict_id = ?`,
    [conflictId],
  );
  if (!saved) throw new Error(`Failed to persist conflict ${conflictId}`);
  return mapConflictRow(saved);
}

export async function listOpenSyncConflicts(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<SyncConflictRow[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM sync_conflicts WHERE owner_sub = ? AND resolution_status = 'OPEN' ORDER BY created_at DESC`,
    [ownerSub],
  );
  return rows.map(mapConflictRow);
}

export async function resolveConflictRow(
  db: DatabaseExecutor,
  conflictId: string,
  resolutionStatus: 'ACCEPTED_SERVER' | 'OVERWROTE_WITH_LOCAL',
  nowIso: string = new Date().toISOString(),
): Promise<void> {
  await db.withExclusiveTransactionAsync(async (txn) => {
    const row = await txn.getFirstAsync<Record<string, unknown>>(
      `SELECT outbox_id FROM sync_conflicts WHERE conflict_id = ?`,
      [conflictId],
    );
    await txn.runAsync(
      `UPDATE sync_conflicts SET resolution_status = ?, resolved_at = ? WHERE conflict_id = ?`,
      [resolutionStatus, nowIso, conflictId],
    );
    if (row?.outbox_id) {
      if (resolutionStatus === 'ACCEPTED_SERVER') {
        await txn.runAsync(`DELETE FROM sync_outbox WHERE outbox_id = ?`, [String(row.outbox_id)]);
      } else {
        await txn.runAsync(
          `UPDATE sync_outbox SET status = 'CANCELLED', updated_at = ? WHERE outbox_id = ?`,
          [nowIso, String(row.outbox_id)],
        );
      }
    }
  });
}
