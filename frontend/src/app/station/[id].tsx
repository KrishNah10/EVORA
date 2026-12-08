import { useCallback, useEffect, useState } from 'react';
import { useLocalSearchParams } from 'expo-router';
import { ScrollView, StyleSheet } from 'react-native';
import { EmptyState, OfflineBanner } from '../../components/feedback';
import { AppBadge, AppCard, AppText } from '../../components/ui';
import {
  getCachedStationById,
  upsertStationsCatalog,
  useEvoraDb,
  type CachedStationRecord,
} from '../../data/local';
import { fetchStationById } from '../../services/api/client';
import { useNetworkStatus } from '../../services/network/netinfo';
import { colors, layout, spacing } from '../../theme';

export default function StationDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const db = useEvoraDb();
  const { isOnline } = useNetworkStatus();
  const [record, setRecord] = useState<CachedStationRecord | null>(null);

  const loadStation = useCallback(async () => {
    if (!id) return;
    const local = await getCachedStationById(db, id);
    if (local) setRecord(local);
    if (isOnline) {
      try {
        const remote = await fetchStationById(id);
        await upsertStationsCatalog(db, [remote]);
        setRecord(await getCachedStationById(db, id));
      } catch {
        // Fallback to SQLite cached copy cleanly
      }
    }
  }, [db, id, isOnline]);

  useEffect(() => {
    void Promise.resolve().then(() => loadStation());
  }, [loadStation]);

  if (!record) {
    return (
      <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
        <EmptyState
          title="Station Not Found Offline"
          description="Connect online to inspect this station."
        />
      </ScrollView>
    );
  }

  const { station, catalogFreshnessTier, availabilityFreshnessTier } = record;

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <OfflineBanner isOnline={isOnline} />
      <AppCard elevated padding="lg" style={styles.card}>
        <AppBadge label={`Cached · ${catalogFreshnessTier}`} tone="info" />
        <AppText variant="h2">{station.name}</AppText>
        <AppText variant="bodySmall" color={colors.text.secondary}>
          {station.operatorName ?? 'Operator Unknown'} · {station.addressLine ?? station.city ?? 'Kerala'}
        </AppText>
        <AppText variant="caption" color={colors.text.secondary}>
          Availability source: {station.availabilitySource} (freshness: {availabilityFreshnessTier})
          {station.lastStatusSyncedAt ? ` · synced ${station.lastStatusSyncedAt}` : ''}
        </AppText>
      </AppCard>

      {station.connectors.map((c) => (
        <AppCard key={c.id} padding="md" style={styles.card}>
          <AppBadge
            label={`${c.connectorType} · ${c.maxPowerKw} kW`}
            tone={c.availabilityStatus === 'AVAILABLE' ? 'success' : 'warning'}
          />
          <AppText variant="bodySmall">
            Code: {c.connectorCode} · Cached Status: {c.availabilityStatus}
          </AppText>
          <AppText variant="caption" color={colors.text.secondary}>
            Tariff: {c.tariffPerKwhInr ?? 'Unlisted'} INR/kWh · Provenance: {c.statusSource}
          </AppText>
        </AppCard>
      ))}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.md },
  card: { gap: spacing.xs },
});
