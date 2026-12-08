import { useCallback, useEffect, useState } from 'react';
import { useFocusEffect, useRouter } from 'expo-router';
import { ScrollView, StyleSheet, View } from 'react-native';
import { useQuery } from '@tanstack/react-query';
import {
  OfflineBanner,
  SyncStatusBadge,
} from '../../components/feedback';
import { AppBadge, AppButton, AppCard, AppText } from '../../components/ui';
import {
  ANONYMOUS_DRAFT_OWNER,
  listAnonymousJourneyDrafts,
  listCachedBatterySpecs,
  listCachedStations,
  listLocalJourneys,
  listLocalVehicles,
  useEvoraDb,
} from '../../data/local';
import { fetchHealth } from '../../services/api/client';
import { useAuth } from '../../services/auth';
import { useNetworkStatus } from '../../services/network/netinfo';
import { useSync } from '../../services/sync';
import { useUiStore } from '../../store/uiStore';
import { colors, layout, spacing } from '../../theme';

export default function HomeScreen() {
  const router = useRouter();
  const db = useEvoraDb();
  const { status: authStatus, session, signIn, completeKeycloakDeletion } = useAuth();
  const { isOnline } = useNetworkStatus();
  const { pendingCount, conflicts, isSyncing, syncMeta, triggerSyncNow } = useSync();
  const notice = useUiStore((s) => s.notice);
  const dismissNotice = useUiStore((s) => s.dismissNotice);

  const [counts, setCounts] = useState({
    specs: 0,
    stations: 0,
    vehicles: 0,
    journeys: 0,
    drafts: 0,
  });

  const userSub = session?.sub ?? null;
  const ownerSub = userSub ?? ANONYMOUS_DRAFT_OWNER;

  const healthQuery = useQuery({
    queryKey: ['health'],
    queryFn: fetchHealth,
    retry: 1,
  });

  const loadLocalSummary = useCallback(async () => {
    const [specs, stations, drafts, vehicles, journeys] = await Promise.all([
      listCachedBatterySpecs(db),
      listCachedStations(db),
      listAnonymousJourneyDrafts(db),
      userSub ? listLocalVehicles(db, userSub) : Promise.resolve([]),
      userSub ? listLocalJourneys(db, userSub) : Promise.resolve([]),
    ]);
    setCounts({
      specs: specs.length,
      stations: stations.length,
      drafts: drafts.length,
      vehicles: vehicles.length,
      journeys: journeys.length,
    });
  }, [db, userSub]);

  useFocusEffect(
    useCallback(() => {
      void Promise.resolve().then(() => loadLocalSummary());
    }, [loadLocalSummary]),
  );

  useEffect(() => {
    void Promise.resolve().then(() => loadLocalSummary());
  }, [loadLocalSummary, syncMeta?.syncCursor, pendingCount]);

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <OfflineBanner
        isOnline={isOnline}
        lastSyncedLabel={syncMeta ? `cursor ${syncMeta.syncCursor}` : null}
      />

      {notice ? (
        <AppCard elevated padding="md" style={styles.card}>
          <AppBadge label={notice.tone.toUpperCase()} tone={notice.tone} />
          <AppText variant="bodySmall">{notice.message}</AppText>
          <AppButton label="Dismiss" variant="secondary" onPress={dismissNotice} />
        </AppCard>
      ) : null}

      <View style={styles.headerRow}>
        <View style={styles.headerText}>
          <AppText variant="caption" color={colors.brand.primary}>
            EVORA · KERALA PILOT
          </AppText>
          <AppText variant="h1">Offline-First Mobility</AppText>
        </View>
        <SyncStatusBadge
          pendingCount={pendingCount}
          conflictCount={conflicts.length}
          isSyncing={isSyncing}
          authenticated={authStatus === 'authenticated'}
        />
      </View>

      {authStatus === 'account_deleted_pending_identity' ? (
        <AppCard elevated padding="lg" style={styles.card}>
          <AppBadge label="Action Required" tone="error" />
          <AppText variant="h3">Finish Account Deletion</AppText>
          <AppText variant="bodySmall" color={colors.text.secondary}>
            Your EVORA server data has been permanently deleted (403 Account deleted). Complete
            sign-in account removal in Keycloak to clean up all credentials.
          </AppText>
          <AppButton
            label="Complete Keycloak Account Removal"
            onPress={() => void completeKeycloakDeletion()}
          />
        </AppCard>
      ) : null}

      {authStatus === 'reauth_required' ? (
        <AppCard elevated padding="lg" style={styles.card}>
          <AppBadge label="Session Expired" tone="warning" />
          <AppText variant="bodySmall" color={colors.text.secondary}>
            Your offline journeys remain safe locally. Sign in again to resume cloud sync.
          </AppText>
          <AppButton label="Re-authenticate" onPress={() => void signIn()} />
        </AppCard>
      ) : null}

      <AppCard elevated padding="lg" style={styles.card}>
        <View style={styles.cardRow}>
          <AppText variant="h3">Backend & Connectivity</AppText>
          <AppBadge
            label={
              healthQuery.isSuccess
                ? `API ${healthQuery.data.status}`
                : isOnline
                  ? 'API Checking'
                  : 'Offline'
            }
            tone={healthQuery.isSuccess ? 'success' : 'warning'}
          />
        </View>
        <AppText variant="bodySmall" color={colors.text.secondary}>
          Identity: {session?.email ?? 'Anonymous guest'} ({ownerSub.slice(0, 14)})
        </AppText>
        <AppText variant="caption" color={colors.text.secondary}>
          Sync cursor: {syncMeta?.syncCursor ?? 0} · Outbox pending: {pendingCount} · Open
          conflicts: {conflicts.length}
        </AppText>
        <View style={styles.buttonRow}>
          {authStatus === 'authenticated' ? (
            <AppButton
              label={isSyncing ? 'Syncing...' : 'Sync Now'}
              loading={isSyncing}
              onPress={() => void triggerSyncNow()}
            />
          ) : (
            <AppButton label="Sign In (Keycloak)" onPress={() => void signIn()} />
          )}
        </View>
      </AppCard>

      <AppCard padding="lg" style={styles.card}>
        <AppText variant="h3">Local SQLite Store Summary</AppText>
        <AppText variant="bodySmall" color={colors.text.secondary}>
          Cached Specs: {counts.specs} · Cached Stations: {counts.stations}
        </AppText>
        <AppText variant="bodySmall" color={colors.text.secondary}>
          Vehicles: {counts.vehicles} · Journeys: {counts.journeys} · Guest Drafts: {counts.drafts}
        </AppText>
        <View style={styles.buttonRow}>
          <AppButton
            label="Plan Journey"
            onPress={() => router.push('/(tabs)/planner')}
          />
          <AppButton
            label="Settings & Sync"
            variant="secondary"
            onPress={() => router.push('/(tabs)/settings')}
          />
        </View>
      </AppCard>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.lg, paddingBottom: spacing.xxxl },
  headerRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: spacing.sm,
  },
  headerText: { flex: 1, gap: spacing.xs },
  card: { gap: spacing.sm },
  cardRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: spacing.sm,
  },
  buttonRow: { flexDirection: 'row', gap: spacing.sm, flexWrap: 'wrap', marginTop: spacing.xs },
});
