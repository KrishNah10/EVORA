import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useState,
  type ReactNode,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  ANONYMOUS_DRAFT_OWNER,
  countPendingOutboxItems,
  listAllOutboxItems,
  listOpenSyncConflicts,
  useEvoraDb,
  wipeAllAuthenticatedUserData,
  wipeUserOwnedData,
  type SyncConflictRow,
  type SyncMetaRow,
  type SyncOutboxRow,
  getSyncMeta,
} from '../../data/local';
import { authManager, useAuth } from '../auth';
import { useNetworkStatus } from '../network/netinfo';
import { runFullSyncCycle, type SyncRunSummary } from './syncEngine';

interface SyncContextValue {
  syncMeta: SyncMetaRow | null;
  pendingCount: number;
  outboxItems: SyncOutboxRow[];
  conflicts: SyncConflictRow[];
  isSyncing: boolean;
  lastSyncSummary: SyncRunSummary | null;
  triggerSyncNow: () => Promise<SyncRunSummary | null>;
  refreshSyncDiagnostics: () => Promise<void>;
}

const SyncContext = createContext<SyncContextValue | null>(null);

export function SyncProvider({ children }: { children: ReactNode }) {
  const db = useEvoraDb();
  const queryClient = useQueryClient();
  const { status, session } = useAuth();
  const { isOnline } = useNetworkStatus();
  const userSub = session?.sub ?? null;
  const ownerSub = userSub ?? ANONYMOUS_DRAFT_OWNER;

  const [syncMeta, setSyncMeta] = useState<SyncMetaRow | null>(null);
  const [pendingCount, setPendingCount] = useState(0);
  const [outboxItems, setOutboxItems] = useState<SyncOutboxRow[]>([]);
  const [conflicts, setConflicts] = useState<SyncConflictRow[]>([]);
  const [isSyncing, setIsSyncing] = useState(false);
  const [lastSyncSummary, setLastSyncSummary] = useState<SyncRunSummary | null>(null);

  const refreshSyncDiagnostics = useCallback(async () => {
    if (!userSub) {
      setSyncMeta(null);
      setPendingCount(0);
      setOutboxItems([]);
      setConflicts([]);
      return;
    }
    const [meta, pending, allItems, openConflicts] = await Promise.all([
      getSyncMeta(db, userSub),
      countPendingOutboxItems(db, userSub),
      listAllOutboxItems(db, userSub),
      listOpenSyncConflicts(db, userSub),
    ]);
    setSyncMeta(meta);
    setPendingCount(pending);
    setOutboxItems(allItems);
    setConflicts(openConflicts);
  }, [db, userSub]);

  useEffect(() => {
    authManager.setLifecycleHandler(async (action, previousSub) => {
      if (action === 'switch_user' && previousSub) {
        await wipeUserOwnedData(db, previousSub, true);
      } else if (action === 'sign_out' || action === 'account_deleted') {
        if (previousSub) {
          await wipeUserOwnedData(db, previousSub, true);
        } else {
          await wipeAllAuthenticatedUserData(db, true);
        }
      }
      queryClient.clear();
      setSyncMeta(null);
      setPendingCount(0);
      setOutboxItems([]);
      setConflicts([]);
      setLastSyncSummary(null);
    });
  }, [db, queryClient]);

  const triggerSyncNow = useCallback(async (): Promise<SyncRunSummary | null> => {
    if (status !== 'authenticated' || !userSub) {
      return null;
    }
    setIsSyncing(true);
    try {
      const summary = await runFullSyncCycle(db, userSub);
      setLastSyncSummary(summary);
      await refreshSyncDiagnostics();
      await queryClient.invalidateQueries();
      return summary;
    } finally {
      setIsSyncing(false);
    }
  }, [db, queryClient, refreshSyncDiagnostics, status, userSub]);

  useEffect(() => {
    void Promise.resolve().then(() => refreshSyncDiagnostics());
  }, [ownerSub, refreshSyncDiagnostics]);

  // Flush & pull cleanly whenever signed in AND connectivity returns
  useEffect(() => {
    if (status === 'authenticated' && isOnline && userSub) {
      void Promise.resolve().then(() => triggerSyncNow());
    }
  }, [status, isOnline, userSub, triggerSyncNow]);

  return (
    <SyncContext.Provider
      value={{
        syncMeta,
        pendingCount,
        outboxItems,
        conflicts,
        isSyncing,
        lastSyncSummary,
        triggerSyncNow,
        refreshSyncDiagnostics,
      }}
    >
      {children}
    </SyncContext.Provider>
  );
}

export function useSync(): SyncContextValue {
  const ctx = useContext(SyncContext);
  if (!ctx) {
    throw new Error('useSync must be used inside SyncProvider');
  }
  return ctx;
}
