import { useCallback, useEffect, useState } from 'react';
import { useFocusEffect, useRouter } from 'expo-router';
import { Alert, ScrollView, StyleSheet, View } from 'react-native';
import { EmptyState, OfflineBanner } from '../../components/feedback';
import { AppBadge, AppButton, AppCard, AppInput, AppText } from '../../components/ui';
import {
  ANONYMOUS_DRAFT_OWNER,
  deleteJourneyDraft,
  listAnonymousJourneyDrafts,
  listJourneyDraftsForOwner,
  listLocalJourneys,
  listLocalVehicles,
  saveJourneyDraft,
  useEvoraDb,
  type LocalJourneyDraft,
} from '../../data/local';
import {
  WaypointsSummaryV1Schema,
  type JourneyResponse,
  type VehicleResponse,
  type WaypointsSummaryV1,
} from '../../services/api/schemas';
import { useAuth } from '../../services/auth';
import { useNetworkStatus } from '../../services/network/netinfo';
import {
  createJourneyOfflineFirst,
  deleteEntityOfflineFirst,
  promoteDraftToJourney,
  useSync,
} from '../../services/sync';
import { useUiStore } from '../../store/uiStore';
import { colors, layout, spacing } from '../../theme';

export default function PlannerScreen() {
  const router = useRouter();
  const db = useEvoraDb();
  const { status: authStatus, session } = useAuth();
  const { isOnline } = useNetworkStatus();
  const { refreshSyncDiagnostics, triggerSyncNow, syncMeta, pendingCount } = useSync();

  const plannerInput = useUiStore((s) => s.plannerInput);
  const setPlannerField = useUiStore((s) => s.setPlannerField);
  const loadPlannerFromDraft = useUiStore((s) => s.loadPlannerFromDraft);
  const resetPlannerInput = useUiStore((s) => s.resetPlannerInput);

  const [vehicles, setVehicles] = useState<VehicleResponse[]>([]);
  const [journeys, setJourneys] = useState<JourneyResponse[]>([]);
  const [drafts, setDrafts] = useState<LocalJourneyDraft[]>([]);
  const [includeMidStop, setIncludeMidStop] = useState(true);
  const [stopName, setStopName] = useState('Adimali Fast Charger');
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  const userSub = session?.sub ?? null;
  const ownerSub = userSub ?? ANONYMOUS_DRAFT_OWNER;

  const loadLocal = useCallback(async () => {
    const [guestDrafts, ownerDrafts, localVehicles, localJourneys] = await Promise.all([
      listAnonymousJourneyDrafts(db),
      userSub ? listJourneyDraftsForOwner(db, userSub) : Promise.resolve([]),
      userSub ? listLocalVehicles(db, userSub) : Promise.resolve([]),
      userSub ? listLocalJourneys(db, userSub) : Promise.resolve([]),
    ]);
    const mergedDrafts = userSub ? [...ownerDrafts, ...guestDrafts] : guestDrafts;
    setDrafts(mergedDrafts);
    setVehicles(localVehicles);
    setJourneys(localJourneys);
    if (!plannerInput.vehicleId && localVehicles.length > 0) {
      setPlannerField('vehicleId', localVehicles[0].id);
    }
  }, [db, plannerInput.vehicleId, setPlannerField, userSub]);

  useFocusEffect(
    useCallback(() => {
      void Promise.resolve().then(() => loadLocal());
    }, [loadLocal]),
  );

  useEffect(() => {
    void Promise.resolve().then(() => loadLocal());
  }, [loadLocal, syncMeta?.syncCursor, pendingCount]);

  const selectedVehicle =
    vehicles.find((v) => v.id === plannerInput.vehicleId) ?? vehicles[0] ?? null;

  const parsedInitialSoc = Number.parseFloat(plannerInput.initialSocPct) || 85;
  const parsedTargetSoc = Number.parseFloat(plannerInput.targetArrivalSocPct) || 20;
  const reserveWarning =
    selectedVehicle !== null && parsedTargetSoc < selectedVehicle.minReserveSocPct;

  const buildWaypoints = (): WaypointsSummaryV1 | null => {
    const oLat = Number.parseFloat(plannerInput.originLatitude) || 9.931233;
    const oLon = Number.parseFloat(plannerInput.originLongitude) || 76.267304;
    const dLat = Number.parseFloat(plannerInput.destinationLatitude) || 10.088933;
    const dLon = Number.parseFloat(plannerInput.destinationLongitude) || 77.059525;

    const waypoints: WaypointsSummaryV1['waypoints'] = [
      {
        sequence: 0,
        type: 'ORIGIN',
        latitude: oLat,
        longitude: oLon,
        name: plannerInput.originName || 'Origin',
        socPct: parsedInitialSoc,
      },
    ];
    if (includeMidStop) {
      waypoints.push({
        sequence: 1,
        type: 'CHARGING_STOP',
        latitude: Number(((oLat + dLat) / 2).toFixed(6)),
        longitude: Number(((oLon + dLon) / 2).toFixed(6)),
        name: stopName.trim() || 'Charging Stop',
        chargeDurationMinutes: 25,
      });
    }
    waypoints.push({
      sequence: waypoints.length,
      type: 'DESTINATION',
      latitude: dLat,
      longitude: dLon,
      name: plannerInput.destinationName || 'Destination',
      socPct: parsedTargetSoc,
    });
    return WaypointsSummaryV1Schema.parse({ schemaVersion: 1, waypoints });
  };

  const handleSaveDraft = async () => {
    const waypoints = buildWaypoints();
    await saveJourneyDraft(db, {
      ownerSub,
      title: plannerInput.title.trim() || `${plannerInput.originName} -> ${plannerInput.destinationName}`,
      vehicleId: selectedVehicle?.id ?? null,
      specId: selectedVehicle?.batterySpecId ?? null,
      originName: plannerInput.originName.trim() || 'Origin',
      originLatitude: Number.parseFloat(plannerInput.originLatitude) || 9.931233,
      originLongitude: Number.parseFloat(plannerInput.originLongitude) || 76.267304,
      destinationName: plannerInput.destinationName.trim() || 'Destination',
      destinationLatitude: Number.parseFloat(plannerInput.destinationLatitude) || 10.088933,
      destinationLongitude: Number.parseFloat(plannerInput.destinationLongitude) || 77.059525,
      initialSocPct: parsedInitialSoc,
      targetArrivalSocPct: parsedTargetSoc,
      waypointsSummaryJson: waypoints ? JSON.stringify(waypoints) : null,
    });
    setStatusMessage(`Draft saved locally (${ownerSub === ANONYMOUS_DRAFT_OWNER ? 'Guest' : 'Account'}).`);
    await loadLocal();
  };

  const handleCreateJourney = async () => {
    if (authStatus !== 'authenticated' || !session?.sub) {
      Alert.alert(
        'Save as Guest Draft?',
        'You are signed out. Save your route as an offline guest draft cleanly or sign in first.',
      );
      return;
    }
    if (!selectedVehicle) {
      Alert.alert('Vehicle Required', 'Add or select a vehicle in the Vehicle tab first.');
      return;
    }
    try {
      const waypoints = buildWaypoints();
      const created = await createJourneyOfflineFirst(db, session.sub, {
        vehicleId: selectedVehicle.id,
        vehicleMinReserveSocPct: selectedVehicle.minReserveSocPct,
        title: plannerInput.title.trim() || `${plannerInput.originName} -> ${plannerInput.destinationName}`,
        originName: plannerInput.originName.trim() || 'Origin',
        originLatitude: Number.parseFloat(plannerInput.originLatitude) || 9.931233,
        originLongitude: Number.parseFloat(plannerInput.originLongitude) || 76.267304,
        destinationName: plannerInput.destinationName.trim() || 'Destination',
        destinationLatitude: Number.parseFloat(plannerInput.destinationLatitude) || 10.088933,
        destinationLongitude: Number.parseFloat(plannerInput.destinationLongitude) || 77.059525,
        initialSocPct: parsedInitialSoc,
        targetArrivalSocPct: parsedTargetSoc,
        waypointsSummary: waypoints,
      });
      resetPlannerInput();
      setStatusMessage(
        isOnline
          ? `Journey ${created.journey.title ?? ''} queued and syncing...`
          : `Journey saved offline to SQLite outbox.`,
      );
      await refreshSyncDiagnostics();
      await loadLocal();
      if (isOnline) {
        await triggerSyncNow();
        await loadLocal();
      }
    } catch (err) {
      setStatusMessage(err instanceof Error ? err.message : 'Validation failed');
    }
  };

  const handlePromoteDraft = async (draft: LocalJourneyDraft) => {
    if (authStatus !== 'authenticated' || !session?.sub) {
      Alert.alert('Sign In First', 'Sign in on Settings to promote a guest draft.');
      return;
    }
    if (!selectedVehicle) {
      Alert.alert('Select Vehicle', 'Choose or create a vehicle on the Vehicle tab first.');
      return;
    }
    await promoteDraftToJourney(db, session.sub, draft.draftId, selectedVehicle);
    setStatusMessage(`Promoted draft "${draft.title ?? draft.originName}" using ${selectedVehicle.nickname}.`);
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

      <AppCard elevated padding="md" style={styles.card}>
        <AppText variant="h2">Plan EV Journey</AppText>
        {vehicles.length > 0 ? (
          <View style={styles.row}>
            {vehicles.map((v) => (
              <AppButton
                key={v.id}
                label={`${v.nickname} (${v.minReserveSocPct}% min)`}
                variant={selectedVehicle?.id === v.id ? 'primary' : 'secondary'}
                onPress={() => setPlannerField('vehicleId', v.id)}
              />
            ))}
          </View>
        ) : (
          <AppText variant="caption" color={colors.text.secondary}>
            {authStatus === 'authenticated'
              ? 'No vehicles found yet. Add one on the Vehicle tab.'
              : 'Guest mode: save drafts offline now, promote after sign-in.'}
          </AppText>
        )}

        <AppInput
          label="Origin"
          value={plannerInput.originName}
          onChangeText={(t) => setPlannerField('originName', t)}
        />
        <AppInput
          label="Destination"
          value={plannerInput.destinationName}
          onChangeText={(t) => setPlannerField('destinationName', t)}
        />
        <View style={styles.row}>
          <View style={styles.half}>
            <AppInput
              label="Start SoC %"
              keyboardType="numeric"
              value={plannerInput.initialSocPct}
              onChangeText={(t) => setPlannerField('initialSocPct', t)}
            />
          </View>
          <View style={styles.half}>
            <AppInput
              label="Target Arrival SoC %"
              keyboardType="numeric"
              value={plannerInput.targetArrivalSocPct}
              onChangeText={(t) => setPlannerField('targetArrivalSocPct', t)}
            />
          </View>
        </View>

        {reserveWarning && selectedVehicle ? (
          <AppBadge
            label={`Warning: Target ${parsedTargetSoc}% < vehicle min reserve ${selectedVehicle.minReserveSocPct}% (value preserved)`}
            tone="warning"
          />
        ) : null}

        <AppButton
          label={includeMidStop ? 'Mid Charging Stop: Included' : 'Mid Charging Stop: None'}
          variant="secondary"
          onPress={() => setIncludeMidStop((v) => !v)}
        />
        {includeMidStop ? (
          <AppInput label="Waypoint / Charger Stop Name" value={stopName} onChangeText={setStopName} />
        ) : null}

        <View style={styles.row}>
          <AppButton label="Save Offline Draft" variant="secondary" onPress={() => void handleSaveDraft()} />
          <AppButton label="Create Journey" onPress={() => void handleCreateJourney()} />
        </View>
        {statusMessage ? (
          <AppText variant="caption" color={colors.text.secondary}>
            {statusMessage}
          </AppText>
        ) : null}
      </AppCard>

      <View style={styles.section}>
        <AppText variant="h3">Saved Local Drafts ({drafts.length})</AppText>
        {drafts.map((d) => (
          <AppCard key={d.draftId} padding="md" style={styles.card}>
            <View style={styles.rowBetween}>
              <AppText variant="body">{d.title ?? `${d.originName} -> ${d.destinationName}`}</AppText>
              <AppBadge
                label={d.ownerSub === ANONYMOUS_DRAFT_OWNER ? 'Guest Draft' : 'Saved Draft'}
                tone="info"
              />
            </View>
            <AppText variant="caption" color={colors.text.secondary}>
              {d.originName} → {d.destinationName} · Start {d.initialSocPct}% → Target{' '}
              {d.targetArrivalSocPct}%
            </AppText>
            <View style={styles.row}>
              <AppButton
                label="Load Form"
                variant="secondary"
                onPress={() =>
                  loadPlannerFromDraft({
                    title: d.title ?? '',
                    originName: d.originName,
                    originLatitude: String(d.originLatitude),
                    originLongitude: String(d.originLongitude),
                    destinationName: d.destinationName,
                    destinationLatitude: String(d.destinationLatitude),
                    destinationLongitude: String(d.destinationLongitude),
                    initialSocPct: String(d.initialSocPct),
                    targetArrivalSocPct: String(d.targetArrivalSocPct),
                  })
                }
              />
              {authStatus === 'authenticated' ? (
                <AppButton label="Promote to Journey" onPress={() => void handlePromoteDraft(d)} />
              ) : null}
              <AppButton
                label="Delete"
                variant="secondary"
                onPress={() => void deleteJourneyDraft(db, d.draftId).then(loadLocal)}
              />
            </View>
          </AppCard>
        ))}
      </View>

      <View style={styles.section}>
        <AppText variant="h3">Synced / Offline Journeys ({journeys.length})</AppText>
        {journeys.length === 0 ? (
          <EmptyState
            title="No Journeys Saved"
            description="Create a journey above or promote a saved guest draft."
          />
        ) : (
          journeys.map((j) => (
            <AppCard key={j.id} padding="md" style={styles.card}>
              <View style={styles.rowBetween}>
                <AppText variant="h3">{j.title ?? `${j.originName} -> ${j.destinationName}`}</AppText>
                <AppBadge label={`v${j.syncVersion} · ${j.journeyStatus}`} tone="success" />
              </View>
              {j.targetBelowReserveWarning ? (
                <AppBadge
                  label={`Target ${j.targetArrivalSocPct}% < reserve ${j.vehicleMinReserveSocPct}%`}
                  tone="warning"
                />
              ) : null}
              <AppText variant="caption" color={colors.text.secondary}>
                {j.originName} → {j.destinationName} · Start {j.initialSocPct}%
              </AppText>
              <View style={styles.row}>
                <AppButton label="Open Journey" onPress={() => router.push(`/journey/${j.id}`)} />
                <AppButton
                  label="Delete"
                  variant="secondary"
                  onPress={() => {
                    if (!session?.sub) return;
                    void deleteEntityOfflineFirst(db, session.sub, 'JOURNEY', j.id, j.syncVersion)
                      .then(refreshSyncDiagnostics)
                      .then(loadLocal);
                  }}
                />
              </View>
            </AppCard>
          ))
        )}
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.lg, paddingBottom: spacing.xxxl },
  section: { gap: spacing.sm },
  card: { gap: spacing.sm },
  row: { flexDirection: 'row', gap: spacing.sm, flexWrap: 'wrap' },
  half: { flex: 1, minWidth: 130 },
  rowBetween: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: spacing.sm,
    flexWrap: 'wrap',
  },
});
