import { useCallback, useEffect, useState } from 'react';
import { useRouter } from 'expo-router';
import { ScrollView, StyleSheet, View } from 'react-native';
import { EmptyState, OfflineBanner } from '../../components/feedback';
import { AppBadge, AppButton, AppCard, AppText } from '../../components/ui';
import {
  listCachedStations,
  upsertStationsCatalog,
  useEvoraDb,
  type CachedStationRecord,
} from '../../data/local';
import { searchStations } from '../../services/api/client';
import { useNetworkStatus } from '../../services/network/netinfo';
import { type CatalogConnectorFilter, useUiStore } from '../../store/uiStore';
import { colors, layout, spacing } from '../../theme';

const CONNECTOR_OPTIONS: { label: string; value: CatalogConnectorFilter | null }[] = [
  { label: 'All', value: null },
  { label: 'CCS2', value: 'CCS2' },
  { label: 'Type 2', value: 'TYPE_2' },
  { label: 'Bharat DC', value: 'BHARAT_DC_001' },
];

export default function StationsScreen() {
  const router = useRouter();
  const db = useEvoraDb();
  const { isOnline } = useNetworkStatus();

  const viewMode = useUiStore((s) => s.stationViewMode);
  const connectorFilter = useUiStore((s) => s.connectorFilter);
  const minPowerKw = useUiStore((s) => s.minPowerKwFilter);
  const setViewMode = useUiStore((s) => s.setStationViewMode);
  const setConnectorFilter = useUiStore((s) => s.setConnectorFilter);
  const setMinPowerKw = useUiStore((s) => s.setMinPowerKwFilter);

  const [stations, setStations] = useState<CachedStationRecord[]>([]);
  const [statusMsg, setStatusMsg] = useState<string | null>(null);

  const loadLocal = useCallback(async () => {
    const rows = await listCachedStations(db, {
      connectorType: connectorFilter,
      minPowerKw,
    });
    setStations(rows);
  }, [connectorFilter, db, minPowerKw]);

  useEffect(() => {
    void Promise.resolve().then(() => loadLocal());
  }, [loadLocal]);

  const handleRefreshStations = async () => {
    if (!isOnline) {
      setStatusMsg('Offline: showing stations stored in SQLite.');
      return;
    }
    try {
      // Kochi-Munnar Kerala pilot corridor bounding box (strictly <= 2.0 deg backend limit)
      const res = await searchStations({
        minLat: 9.2,
        maxLat: 10.8,
        minLon: 75.8,
        maxLon: 77.5,
        connectorType: connectorFilter,
        minPowerKw,
        limit: 50,
      });
      await upsertStationsCatalog(db, res.stations);
      setStatusMsg(`Cached ${res.stations.length} stations (truncated=${res.truncated}).`);
      await loadLocal();
    } catch (err) {
      setStatusMsg(err instanceof Error ? err.message : 'Station fetch error');
    }
  };

  return (
    <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
      <OfflineBanner isOnline={isOnline} />

      <AppCard elevated padding="md" style={styles.card}>
        <View style={styles.rowBetween}>
          <AppText variant="h3">Kerala Corridor Chargers</AppText>
          <AppButton
            label={viewMode === 'list' ? 'Map Summary' : 'List View'}
            variant="secondary"
            onPress={() => setViewMode(viewMode === 'list' ? 'map' : 'list')}
          />
        </View>
        <View style={styles.row}>
          {CONNECTOR_OPTIONS.map((opt) => (
            <AppButton
              key={opt.label}
              label={opt.label}
              variant={connectorFilter === opt.value ? 'primary' : 'secondary'}
              onPress={() => setConnectorFilter(opt.value)}
            />
          ))}
        </View>
        <View style={styles.row}>
          <AppButton
            label="Any kW"
            variant={minPowerKw === null ? 'primary' : 'secondary'}
            onPress={() => setMinPowerKw(null)}
          />
          <AppButton
            label=">= 22 kW"
            variant={minPowerKw === 22 ? 'primary' : 'secondary'}
            onPress={() => setMinPowerKw(22)}
          />
          <AppButton
            label=">= 50 kW"
            variant={minPowerKw === 50 ? 'primary' : 'secondary'}
            onPress={() => setMinPowerKw(50)}
          />
          <AppButton label="Fetch Online" onPress={() => void handleRefreshStations()} />
        </View>
        {statusMsg ? (
          <AppText variant="caption" color={colors.text.secondary}>
            {statusMsg}
          </AppText>
        ) : null}
      </AppCard>

      {stations.length === 0 ? (
        <EmptyState
          title="No Cached Stations Match"
          description="Fetch public corridor stations when online or adjust filters."
          actionLabel="Refresh Stations"
          onAction={() => void handleRefreshStations()}
        />
      ) : (
        stations.map(({ station, catalogFreshnessTier, availabilityFreshnessTier }) => (
          <AppCard key={station.id} padding="md" style={styles.card}>
            <View style={styles.rowBetween}>
              <AppText variant="h3">{station.name}</AppText>
              <AppBadge
                label={`Cached · ${catalogFreshnessTier}`}
                tone={catalogFreshnessTier === 'fresh' ? 'success' : 'warning'}
              />
            </View>
            <AppText variant="bodySmall" color={colors.text.secondary}>
              {station.city ?? 'Kerala'} · ({station.latitude.toFixed(4)},{' '}
              {station.longitude.toFixed(4)})
            </AppText>
            <AppText variant="caption" color={colors.text.secondary}>
              Status provenance: {station.availabilitySource} ({availabilityFreshnessTier}
              {station.lastStatusSyncedAt ? `, synced ${station.lastStatusSyncedAt}` : ''}) · NOT
              guaranteed live
            </AppText>
            <AppButton
              label="View Connectors"
              variant="secondary"
              onPress={() => router.push(`/station/${station.id}`)}
            />
          </AppCard>
        ))
      )}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background.background },
  content: { padding: layout.screenHorizontalPadding, gap: spacing.md, paddingBottom: spacing.xxxl },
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
