import { useCallback, useEffect, useState } from 'react';
import { useLocalSearchParams } from 'expo-router';
import { ScrollView, StyleSheet, View } from 'react-native';
import { EmptyState, OfflineBanner } from '../../components/feedback';
import { AppBadge, AppButton, AppCard, AppInput, AppText } from '../../components/ui';
import {
  getLocalJourneyById,
  listLocalBatteryRecords,
  listLocalChargingSessions,
  listLocalRoutesForJourney,
  useEvoraDb,
} from '../../data/local';
import type {
  BatteryRecordResponse,
  ChargingSessionResponse,
  JourneyResponse,
  JourneyRouteResponse,
} from '../../services/api/schemas';
import { useAuth } from '../../services/auth';
import { useNetworkStatus } from '../../services/network/netinfo';
import {
  logBatteryObservationOfflineFirst,
  logChargingSessionOfflineFirst,
  useSync,
} from '../../services/sync';
import { colors, layout, spacing } from '../../theme';

export default function JourneyDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const db = useEvoraDb();
  const { session } = useAuth();
  const { isOnline } = useNetworkStatus();
  const { refreshSyncDiagnostics, triggerSyncNow } = useSync();

  const [journey, setJourney] = useState<JourneyResponse | null>(null);
  const [routes, setRoutes] = useState<JourneyRouteResponse[]>([]);
  const [sessions, setSessions] = useState<ChargingSessionResponse[]>([]);
  const [readings, setReadings] = useState<BatteryRecordResponse[]>([]);

  const [chargePlace, setChargePlace] = useState('KSEB Fast Charger');
  const [chargeEndSoc, setChargeEndSoc] = useState('82');
  const [socReading, setSocReading] = useState('64');

  const userSub = session?.sub ?? null;

  const loadLocal = useCallback(async () => {
    if (!userSub || !id) return;
    const [j, r, s] = await Promise.all([
      getLocalJourneyById(db, userSub, id),
      listLocalRoutesForJourney(db, userSub, id),
      listLocalChargingSessions(db, userSub, id),
    ]);
    setJourney(j);
    setRoutes(r);
    setSessions(s);
    if (j) {
      const b = await listLocalBatteryRecords(db, userSub, j.vehicleId);
      setReadings(b.filter((item) => item.journeyId === j.id));
    }
  }, [db, id, userSub]);

  useEffect(() => {
    void Promise.resolve().then(() => loadLocal());
  }, [loadLocal]);

  if (!journey) {
    return (
      <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
        <EmptyState
          title="Journey Unavailable"
          description="Sign in or sync journeys to view offline corridor details."
        />
      </ScrollView>
    );
  }

  const handleLogCharge = async () => {
    if (!session?.sub) return;
    await logChargingSessionOfflineFirst(db, session.sub, {
      vehicleId: journey.vehicleId,
      journeyId: journey.id,
      adHocLocationName: chargePlace,
      startSocPct: journey.initialSocPct,
      endSocPct: Number.parseFloat(chargeEndSoc) || 80,
      energyDeliveredKwh: 18.5,
      totalCostInr: 340,
    });
    await refreshSyncDiagnostics();
    await loadLocal();
    if (isOnline) {
      await triggerSyncNow();
      await loadLocal();
    }
  };

  const handleLogSoc = async () => {
    if (!session?.sub) return;
    await logBatteryObservationOfflineFirst(db, session.sub, {
      vehicleId: journey.vehicleId,
      journeyId: journey.id,
      socPct: Number.parseFloat(socReading) || 60,
    });
    await refreshSyncDiagnostics();
    await loadLocal();
    if (isOnline) {
      await triggerSyncNow();
      await loadLocal();
    }
  };

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <OfflineBanner isOnline={isOnline} />
      <AppCard elevated padding="lg" style={styles.card}>
        <AppBadge label={`${journey.journeyStatus} · v${journey.syncVersion}`} tone="success" />
        <AppText variant="h2">{journey.title ?? `${journey.originName} -> ${journey.destinationName}`}</AppText>
        <AppText variant="bodySmall" color={colors.text.secondary}>
          Start SoC: {journey.initialSocPct}% · Target Arrival: {journey.targetArrivalSocPct}% ·
          Vehicle Reserve: {journey.vehicleMinReserveSocPct}%
        </AppText>
        {journey.targetBelowReserveWarning ? (
          <AppBadge label="Target below reserve SoC warning active" tone="warning" />
        ) : null}
      </AppCard>

      <AppCard padding="md" style={styles.card}>
        <AppText variant="h3">Route Snapshots & Waypoints v1 ({routes.length})</AppText>
        {routes.map((rt) => (
          <View key={rt.id} style={styles.subBox}>
            <AppText variant="bodySmall">
              Route v{rt.routeVersion} ({rt.routeSource}) · {rt.totalDistanceKm} km · Est.{' '}
              {rt.estimatedArrivalSocPct}% SoC
            </AppText>
            {rt.waypointsSummary?.waypoints.map((wp) => (
              <AppText key={wp.sequence} variant="caption" color={colors.text.secondary}>
                #{wp.sequence} [{wp.type}] {wp.name ?? 'Waypoint'} ({wp.latitude.toFixed(3)},{' '}
                {wp.longitude.toFixed(3)})
              </AppText>
            ))}
          </View>
        ))}
      </AppCard>

      <AppCard padding="md" style={styles.card}>
        <AppText variant="h3">Log Charging Session ({sessions.length})</AppText>
        <AppInput label="Location / Charger" value={chargePlace} onChangeText={setChargePlace} />
        <AppInput
          label="End SoC %"
          keyboardType="numeric"
          value={chargeEndSoc}
          onChangeText={setChargeEndSoc}
        />
        <AppButton label="Save Charging Log" onPress={() => void handleLogCharge()} />
        {sessions.map((s) => (
          <AppText key={s.id} variant="caption" color={colors.text.secondary}>
            • {s.adHocLocationName ?? 'Station'} · {s.sessionStatus} · End SoC {s.endSocPct ?? '?'}%
          </AppText>
        ))}
      </AppCard>

      <AppCard padding="md" style={styles.card}>
        <AppText variant="h3">Log Battery SoC Reading ({readings.length})</AppText>
        <AppInput
          label="Observed SoC %"
          keyboardType="numeric"
          value={socReading}
          onChangeText={setSocReading}
        />
        <AppButton label="Record SoC Offline-First" variant="secondary" onPress={() => void handleLogSoc()} />
        {readings.slice(0, 5).map((r) => (
          <AppText key={r.id} variant="caption" color={colors.text.secondary}>
            • {r.socPct}% at {r.recordedAt}
          </AppText>
        ))}
      </AppCard>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.md, paddingBottom: spacing.xxxl },
  card: { gap: spacing.sm },
  subBox: {
    paddingTop: spacing.xs,
    borderTopWidth: 1,
    borderTopColor: colors.background.border,
    gap: spacing.xs,
  },
});
