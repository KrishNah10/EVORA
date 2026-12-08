import { useState } from 'react';
import { Alert, ScrollView, StyleSheet, View } from 'react-native';
import { OfflineBanner, SyncStatusBadge } from '../../components/feedback';
import { AppBadge, AppButton, AppCard, AppText } from '../../components/ui';
import {
  runSqliteSelfTest,
  useEvoraDb,
  type SqliteSelfTestReport,
  type SyncConflictRow,
} from '../../data/local';
import { useAuth } from '../../services/auth';
import { useNetworkStatus } from '../../services/network/netinfo';
import {
  eraseAccountOnServerAndDevice,
  resolveConflictAcceptServer,
  resolveConflictOverwriteWithLocal,
  useSync,
} from '../../services/sync';
import { colors, layout, spacing } from '../../theme';

export default function SettingsScreen() {
  const db = useEvoraDb();
  const { status: authStatus, session, signIn, signOut, completeKeycloakDeletion } = useAuth();
  const { isOnline } = useNetworkStatus();
  const {
    syncMeta,
    pendingCount,
    outboxItems,
    conflicts,
    isSyncing,
    lastSyncSummary,
    triggerSyncNow,
    refreshSyncDiagnostics,
  } = useSync();

  const [selfTestReport, setSelfTestReport] = useState<SqliteSelfTestReport | null>(null);
  const [actionStatus, setActionStatus] = useState<string | null>(null);

  const handleSignOut = () => {
    if (pendingCount > 0) {
      Alert.alert(
        'Unsynced Changes Queued',
        `You have ${pendingCount} unsynced offline mutations in the outbox. Signing out will permanently discard them and wipe local user tables.`,
        [
          { text: 'Cancel', style: 'cancel' },
          {
            text: 'Discard & Sign Out',
            style: 'destructive',
            onPress: () => void signOut(),
          },
        ],
      );
      return;
    }
    void signOut();
  };

  const handleDeleteAccount = () => {
    if (!session?.sub) return;
    Alert.alert(
      'Delete EVORA Account Permanently?',
      'This will immediately and permanently delete your EVORA profile, vehicles, journeys, routes, charging logs, and battery history, then launch Keycloak account removal.',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Yes, Erase Everything',
          style: 'destructive',
          onPress: async () => {
            try {
              const res = await eraseAccountOnServerAndDevice(
                db,
                session.sub,
                completeKeycloakDeletion,
              );
              setActionStatus(
                `Account erased on backend=${res.serverDeleted}, refreshInvalidated=${res.refreshRejected}.`,
              );
              await refreshSyncDiagnostics();
            } catch (err) {
              setActionStatus(
                err instanceof Error ? err.message : 'Account deletion failed cleanly on step 1.',
              );
            }
          },
        },
      ],
    );
  };

  const handleAcceptServer = async (conflict: SyncConflictRow) => {
    if (!session?.sub) return;
    await resolveConflictAcceptServer(db, session.sub, conflict);
    setActionStatus(`Conflict ${conflict.entityType} resolved (accepted server state).`);
    await refreshSyncDiagnostics();
  };

  const handleKeepMine = async (conflict: SyncConflictRow) => {
    if (!session?.sub) return;
    await resolveConflictOverwriteWithLocal(db, session.sub, conflict);
    setActionStatus(`Conflict ${conflict.entityType} re-queued with version ${conflict.currentSyncVersion}.`);
    await refreshSyncDiagnostics();
    if (isOnline) {
      await triggerSyncNow();
    }
  };

  const handleRunSelfTest = async () => {
    const report = await runSqliteSelfTest(db);
    setSelfTestReport(report);
    console.log('[EVORA_SQLITE_SELF_TEST]', JSON.stringify(report));
  };

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <OfflineBanner isOnline={isOnline} />

      <AppCard elevated padding="lg" style={styles.card}>
        <View style={styles.rowBetween}>
          <AppText variant="h2">Account & Sync</AppText>
          <SyncStatusBadge
            pendingCount={pendingCount}
            conflictCount={conflicts.length}
            isSyncing={isSyncing}
            authenticated={authStatus === 'authenticated'}
          />
        </View>
        <AppText variant="bodySmall" color={colors.text.secondary}>
          Status: {authStatus}
          {session?.email ? ` · ${session.email}` : ''}
        </AppText>
        <AppText variant="caption" color={colors.text.secondary}>
          Subject: {session?.sub ?? 'None (anonymous)'}
        </AppText>
        <AppText variant="caption" color={colors.text.secondary}>
          Cursor: {syncMeta?.syncCursor ?? 0} / Server Latest: {syncMeta?.latestServerCursor ?? 0}
        </AppText>
        {lastSyncSummary ? (
          <AppText variant="caption" color={colors.text.secondary}>
            Last cycle: flushed={lastSyncSummary.flushedCount}, pulled={lastSyncSummary.pulledChangeCount},
            status={lastSyncSummary.stoppedReason}
            {lastSyncSummary.lastError ? ` (${lastSyncSummary.lastError})` : ''}
          </AppText>
        ) : null}

        <View style={styles.row}>
          {authStatus === 'authenticated' ? (
            <>
              <AppButton
                label={isSyncing ? 'Syncing...' : 'Sync Now'}
                loading={isSyncing}
                onPress={() => void triggerSyncNow()}
              />
              <AppButton label="Sign Out" variant="secondary" onPress={handleSignOut} />
            </>
          ) : (
            <AppButton label="Sign In (Keycloak PKCE)" onPress={() => void signIn()} />
          )}
        </View>
        {actionStatus ? (
          <AppText variant="caption" color={colors.semantic.info}>
            {actionStatus}
          </AppText>
        ) : null}
      </AppCard>

      {conflicts.length > 0 ? (
        <AppCard elevated padding="md" style={styles.card}>
          <AppBadge label={`${conflicts.length} Sync Conflict(s)`} tone="error" />
          <AppText variant="h3">Resolve Version Conflicts (409 OCC)</AppText>
          {conflicts.map((c) => (
            <View key={c.conflictId} style={styles.conflictBox}>
              <AppText variant="bodySmall">
                {c.entityType} ({c.entityId.slice(0, 8)}…) — local expected v
                {c.expectedSyncVersion}, server v{c.currentSyncVersion}
              </AppText>
              <AppText variant="caption" color={colors.text.secondary}>
                Local: {c.localPayloadJson}
              </AppText>
              <AppText variant="caption" color={colors.text.secondary}>
                Server: {c.serverRecordJson ?? 'Unavailable'}
              </AppText>
              <View style={styles.row}>
                <AppButton
                  label="Accept Server"
                  onPress={() => void handleAcceptServer(c)}
                />
                <AppButton
                  label="Keep Mine (Overwrite)"
                  variant="secondary"
                  onPress={() => void handleKeepMine(c)}
                />
              </View>
            </View>
          ))}
        </AppCard>
      ) : null}

      <AppCard padding="md" style={styles.card}>
        <AppText variant="h3">Sync Outbox Queue ({outboxItems.length})</AppText>
        {outboxItems.length === 0 ? (
          <AppText variant="caption" color={colors.text.secondary}>
            No queued offline mutations.
          </AppText>
        ) : (
          outboxItems.map((item) => (
            <AppText key={item.outboxId} variant="caption" color={colors.text.secondary}>
              • [{item.status}] {item.operation} ({item.entityId.slice(0, 8)}…) retries=
              {item.retryCount}
              {item.lastError ? ` · ${item.lastError}` : ''}
            </AppText>
          ))
        )}
      </AppCard>

      <AppCard padding="md" style={styles.card}>
        <AppText variant="h3">Native SQLite Verification (Stage 9)</AppText>
        <AppButton label="Run Native SQLite Self-Test" onPress={() => void handleRunSelfTest()} />
        {selfTestReport ? (
          <View style={styles.conflictBox}>
            <AppBadge
              label={selfTestReport.allPassed ? 'ALL SQLITE CHECKS PASSED' : 'SELF-TEST FAILED'}
              tone={selfTestReport.allPassed ? 'success' : 'error'}
            />
            <AppText variant="caption" color={colors.text.secondary}>
              v{selfTestReport.userVersion} · FK={String(selfTestReport.foreignKeysEnabled)} ·
              journal={selfTestReport.journalMode}
            </AppText>
            {selfTestReport.checks.map((ck) => (
              <AppText
                key={ck.name}
                variant="caption"
                color={ck.passed ? colors.semantic.success : colors.semantic.error}
              >
                {ck.passed ? '✓' : '✗'} {ck.name}: {ck.details}
              </AppText>
            ))}
          </View>
        ) : null}
      </AppCard>

      {authStatus === 'authenticated' ? (
        <AppCard padding="md" style={styles.card}>
          <AppText variant="h3">Danger Zone</AppText>
          <AppText variant="caption" color={colors.text.secondary}>
            Erases EVORA PostgreSQL records immediately and starts Keycloak account removal.
          </AppText>
          <AppButton
            label="Delete Account Permanently"
            variant="secondary"
            onPress={handleDeleteAccount}
          />
        </AppCard>
      ) : null}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.lg, paddingBottom: spacing.xxxl },
  card: { gap: spacing.sm },
  row: { flexDirection: 'row', gap: spacing.sm, flexWrap: 'wrap' },
  rowBetween: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: spacing.sm,
  },
  conflictBox: {
    paddingTop: spacing.xs,
    borderTopWidth: 1,
    borderTopColor: colors.background.border,
    gap: spacing.xs,
  },
});
