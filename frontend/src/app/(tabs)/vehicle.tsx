import { useCallback, useEffect, useState } from 'react';
import { Alert, ScrollView, StyleSheet, View } from 'react-native';
import { EmptyState, OfflineBanner } from '../../components/feedback';
import { AppBadge, AppButton, AppCard, AppInput, AppText } from '../../components/ui';
import {
  listCachedBatterySpecs,
  listLocalVehicles,
  upsertBatterySpecsCatalog,
  useEvoraDb,
  type CachedBatterySpecRecord,
} from '../../data/local';
import { fetchBatterySpecs } from '../../services/api/client';
import type { VehicleResponse } from '../../services/api/schemas';
import { useAuth } from '../../services/auth';
import { useNetworkStatus } from '../../services/network/netinfo';
import {
  createVehicleOfflineFirst,
  deleteEntityOfflineFirst,
  updateVehicleOfflineFirst,
  useSync,
} from '../../services/sync';
import { useUiStore } from '../../store/uiStore';
import { colors, layout, spacing } from '../../theme';

const CATEGORIES = ['ALL', 'FOUR_WHEELER', 'TWO_WHEELER', 'THREE_WHEELER'] as const;

export default function VehicleScreen() {
  const db = useEvoraDb();
  const { status: authStatus, session } = useAuth();
  const { isOnline } = useNetworkStatus();
  const { triggerSyncNow, refreshSyncDiagnostics, syncMeta, pendingCount } = useSync();

  const categoryFilter = useUiStore((s) => s.specCategoryFilter);
  const setCategoryFilter = useUiStore((s) => s.setSpecCategoryFilter);

  const [specs, setSpecs] = useState<CachedBatterySpecRecord[]>([]);
  const [vehicles, setVehicles] = useState<VehicleResponse[]>([]);
  const [selectedSpecId, setSelectedSpecId] = useState<string | null>(null);
  const [nickname, setNickname] = useState('My Nexon EV');
  const [regNo, setRegNo] = useState('KL07EV2026');
  const [minReserve, setMinReserve] = useState('15');
  const [statusMsg, setStatusMsg] = useState<string | null>(null);

  const userSub = session?.sub ?? null;

  const loadData = useCallback(async () => {
    const [cachedSpecs, localVehicles] = await Promise.all([
      listCachedBatterySpecs(db, categoryFilter === 'ALL' ? undefined : categoryFilter),
      userSub ? listLocalVehicles(db, userSub) : Promise.resolve([]),
    ]);
    setSpecs(cachedSpecs);
    setVehicles(localVehicles);
    if (!selectedSpecId && cachedSpecs.length > 0) {
      setSelectedSpecId(cachedSpecs[0].spec.id);
    }
  }, [categoryFilter, db, selectedSpecId, userSub]);

  useEffect(() => {
    void Promise.resolve().then(() => loadData());
  }, [loadData, syncMeta?.syncCursor, pendingCount]);

  const refreshSpecsFromApi = useCallback(async () => {
    if (!isOnline) {
      setStatusMsg('Offline: displaying specs cached in SQLite.');
      return;
    }
    try {
      const remote = await fetchBatterySpecs();
      await upsertBatterySpecsCatalog(db, remote);
      setStatusMsg(`Synced ${remote.length} verified EV battery specs.`);
      await loadData();
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : 'Failed to load specs');
    }
  }, [db, isOnline, loadData]);

  const handleAddVehicle = async () => {
    if (authStatus !== 'authenticated' || !session?.sub) {
      Alert.alert('Sign In Required', 'Sign in on the Settings tab to own and sync vehicles.');
      return;
    }
    const specId = selectedSpecId ?? specs[0]?.spec.id;
    if (!specId) {
      Alert.alert('Select Battery Spec', 'Load or select a battery specification first.');
      return;
    }
    const reserveNum = Math.min(50, Math.max(0, Number.parseFloat(minReserve) || 15));
    await createVehicleOfflineFirst(db, session.sub, {
      batterySpecId: specId,
      nickname: nickname.trim() || 'My EV',
      registrationNumber: regNo.trim() || null,
      minReserveSocPct: reserveNum,
      defaultVehicle: vehicles.length === 0,
    });
    setStatusMsg(isOnline ? 'Vehicle queued; syncing...' : 'Vehicle saved offline to outbox.');
    await refreshSyncDiagnostics();
    await loadData();
    if (isOnline) {
      await triggerSyncNow();
      await loadData();
    }
  };

  const handleSetDefault = async (v: VehicleResponse) => {
    if (!session?.sub) return;
    await updateVehicleOfflineFirst(db, session.sub, v, { defaultVehicle: true });
    await refreshSyncDiagnostics();
    await loadData();
    if (isOnline) {
      await triggerSyncNow();
      await loadData();
    }
  };

  const handleDeleteVehicle = async (v: VehicleResponse) => {
    if (!session?.sub) return;
    await deleteEntityOfflineFirst(db, session.sub, 'VEHICLE', v.id, v.syncVersion);
    await refreshSyncDiagnostics();
    await loadData();
    if (isOnline) {
      await triggerSyncNow();
      await loadData();
    }
  };

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <OfflineBanner isOnline={isOnline} />

      <View style={styles.section}>
        <AppText variant="h2">My Vehicles</AppText>
        {vehicles.length === 0 ? (
          <EmptyState
            title="No Vehicles Yet"
            description={
              authStatus === 'authenticated'
                ? 'Select a verified battery spec below to add your EV.'
                : 'Sign in on Settings to add personal vehicles, or browse the public catalog offline.'
            }
          />
        ) : (
          vehicles.map((v) => (
            <AppCard key={v.id} elevated padding="md" style={styles.card}>
              <View style={styles.rowBetween}>
                <AppText variant="h3">{v.nickname}</AppText>
                <AppBadge
                  label={v.defaultVehicle ? 'Default' : `v${v.syncVersion}`}
                  tone={v.defaultVehicle ? 'success' : 'info'}
                />
              </View>
              <AppText variant="caption" color={colors.text.secondary}>
                Reg: {v.registrationNumber ?? 'N/A'} · Reserve SoC: {v.minReserveSocPct}% ·
                Target: {v.targetChargeSocPct}%
              </AppText>
              <View style={styles.row}>
                {!v.defaultVehicle ? (
                  <AppButton
                    label="Set Default"
                    variant="secondary"
                    onPress={() => void handleSetDefault(v)}
                  />
                ) : null}
                <AppButton
                  label="Delete"
                  variant="secondary"
                  onPress={() => void handleDeleteVehicle(v)}
                />
              </View>
            </AppCard>
          ))
        )}
      </View>

      {authStatus === 'authenticated' ? (
        <AppCard elevated padding="md" style={styles.card}>
          <AppText variant="h3">Add Vehicle (Offline-First)</AppText>
          <AppInput label="Nickname" value={nickname} onChangeText={setNickname} />
          <AppInput label="Registration Plate" value={regNo} onChangeText={setRegNo} />
          <AppInput
            label="Min Reserve SoC % (0-50)"
            keyboardType="numeric"
            value={minReserve}
            onChangeText={setMinReserve}
          />
          <AppText variant="caption" color={colors.text.secondary}>
            Selected Spec:{' '}
            {specs.find((s) => s.spec.id === selectedSpecId)?.spec.model ?? 'Tap a spec below'}
          </AppText>
          <AppButton label="Save & Queue Vehicle" onPress={() => void handleAddVehicle()} />
        </AppCard>
      ) : null}

      <View style={styles.section}>
        <View style={styles.rowBetween}>
          <AppText variant="h2">Battery Spec Catalog (Public)</AppText>
          <AppButton
            label="Refresh"
            variant="secondary"
            onPress={() => void refreshSpecsFromApi()}
          />
        </View>
        {statusMsg ? (
          <AppText variant="caption" color={colors.text.secondary}>
            {statusMsg}
          </AppText>
        ) : null}
        <View style={styles.row}>
          {CATEGORIES.map((cat) => (
            <AppButton
              key={cat}
              label={cat.replace('_', ' ')}
              variant={categoryFilter === cat ? 'primary' : 'secondary'}
              onPress={() => setCategoryFilter(cat)}
            />
          ))}
        </View>

        {specs.slice(0, 12).map(({ spec, freshnessTier }) => (
          <AppCard
            key={spec.id}
            padding="md"
            elevated={selectedSpecId === spec.id}
            style={styles.card}
          >
            <View style={styles.rowBetween}>
              <AppText variant="body">
                {spec.make} {spec.model} {spec.variant ?? ''}
              </AppText>
              <AppBadge
                label={`Cached · ${freshnessTier}`}
                tone={freshnessTier === 'fresh' ? 'success' : 'info'}
              />
            </View>
            <AppText variant="caption" color={colors.text.secondary}>
              {spec.nominalCapacityKwh} kWh nominal · {spec.ratedRangeKm ?? '?'} km rated ·{' '}
              {spec.primaryConnectorType ?? 'N/A'}
            </AppText>
            <AppButton
              label={selectedSpecId === spec.id ? 'Selected' : 'Select Spec'}
              variant={selectedSpecId === spec.id ? 'primary' : 'secondary'}
              onPress={() => setSelectedSpecId(spec.id)}
            />
          </AppCard>
        ))}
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
  rowBetween: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: spacing.sm,
    flexWrap: 'wrap',
  },
});
