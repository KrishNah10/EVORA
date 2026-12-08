import {
  ANONYMOUS_DRAFT_OWNER,
  type DatabaseExecutor,
  type LocalJourneyDraft,
} from '../types';
import { generateUuidV4 } from '../uuid';

function mapDraftRow(r: Record<string, unknown>): LocalJourneyDraft {
  return {
    draftId: String(r.draft_id),
    ownerSub: String(r.owner_sub),
    title: (r.title as string | null) ?? null,
    vehicleId: (r.vehicle_id as string | null) ?? null,
    specId: (r.spec_id as string | null) ?? null,
    originName: String(r.origin_name),
    originLatitude: Number(r.origin_latitude),
    originLongitude: Number(r.origin_longitude),
    destinationName: String(r.destination_name),
    destinationLatitude: Number(r.destination_latitude),
    destinationLongitude: Number(r.destination_longitude),
    initialSocPct: Number(r.initial_soc_pct),
    targetArrivalSocPct: Number(r.target_arrival_soc_pct),
    waypointsSummaryJson: (r.waypoints_summary_json as string | null) ?? null,
    createdAt: String(r.created_at),
    updatedAt: String(r.updated_at),
  };
}

export async function saveJourneyDraft(
  db: DatabaseExecutor,
  input: Omit<LocalJourneyDraft, 'draftId' | 'createdAt' | 'updatedAt'> & {
    draftId?: string;
    nowIso?: string;
  },
): Promise<LocalJourneyDraft> {
  const draftId = input.draftId ?? generateUuidV4();
  const now = input.nowIso ?? new Date().toISOString();
  await db.runAsync(
    `INSERT INTO journey_drafts (
      draft_id, owner_sub, title, vehicle_id, spec_id,
      origin_name, origin_latitude, origin_longitude,
      destination_name, destination_latitude, destination_longitude,
      initial_soc_pct, target_arrival_soc_pct, waypoints_summary_json,
      created_at, updated_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    ON CONFLICT(draft_id) DO UPDATE SET
      owner_sub = excluded.owner_sub,
      title = excluded.title,
      vehicle_id = excluded.vehicle_id,
      spec_id = excluded.spec_id,
      origin_name = excluded.origin_name,
      origin_latitude = excluded.origin_latitude,
      origin_longitude = excluded.origin_longitude,
      destination_name = excluded.destination_name,
      destination_latitude = excluded.destination_latitude,
      destination_longitude = excluded.destination_longitude,
      initial_soc_pct = excluded.initial_soc_pct,
      target_arrival_soc_pct = excluded.target_arrival_soc_pct,
      waypoints_summary_json = excluded.waypoints_summary_json,
      updated_at = excluded.updated_at`,
    [
      draftId,
      input.ownerSub || ANONYMOUS_DRAFT_OWNER,
      input.title ?? null,
      input.vehicleId ?? null,
      input.specId ?? null,
      input.originName,
      input.originLatitude,
      input.originLongitude,
      input.destinationName,
      input.destinationLatitude,
      input.destinationLongitude,
      input.initialSocPct,
      input.targetArrivalSocPct,
      input.waypointsSummaryJson ?? null,
      now,
      now,
    ],
  );
  const saved = await getJourneyDraft(db, draftId);
  if (!saved) throw new Error(`Failed to persist draft ${draftId}`);
  return saved;
}

export async function getJourneyDraft(
  db: DatabaseExecutor,
  draftId: string,
): Promise<LocalJourneyDraft | null> {
  const row = await db.getFirstAsync<Record<string, unknown>>(
    `SELECT * FROM journey_drafts WHERE draft_id = ?`,
    [draftId],
  );
  return row ? mapDraftRow(row) : null;
}

export async function listJourneyDraftsForOwner(
  db: DatabaseExecutor,
  ownerSub: string,
): Promise<LocalJourneyDraft[]> {
  const rows = await db.getAllAsync<Record<string, unknown>>(
    `SELECT * FROM journey_drafts WHERE owner_sub = ? ORDER BY updated_at DESC`,
    [ownerSub],
  );
  return rows.map(mapDraftRow);
}

export async function listAnonymousJourneyDrafts(
  db: DatabaseExecutor,
): Promise<LocalJourneyDraft[]> {
  return listJourneyDraftsForOwner(db, ANONYMOUS_DRAFT_OWNER);
}

export async function deleteJourneyDraft(
  db: DatabaseExecutor,
  draftId: string,
): Promise<void> {
  await db.runAsync(`DELETE FROM journey_drafts WHERE draft_id = ?`, [draftId]);
}
