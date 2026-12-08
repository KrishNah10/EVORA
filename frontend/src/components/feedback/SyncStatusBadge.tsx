import { AppBadge } from '../ui/AppBadge';

export interface SyncStatusBadgeProps {
  pendingCount: number;
  conflictCount: number;
  isSyncing: boolean;
  authenticated: boolean;
}

export function SyncStatusBadge({
  pendingCount,
  conflictCount,
  isSyncing,
  authenticated,
}: SyncStatusBadgeProps) {
  if (!authenticated) {
    return <AppBadge label="Local Only" tone="info" />;
  }
  if (conflictCount > 0) {
    return <AppBadge label={`${conflictCount} Sync Conflict`} tone="error" />;
  }
  if (isSyncing) {
    return <AppBadge label="Syncing..." tone="info" />;
  }
  if (pendingCount > 0) {
    return <AppBadge label={`${pendingCount} Queued`} tone="warning" />;
  }
  return <AppBadge label="Synced" tone="success" />;
}
