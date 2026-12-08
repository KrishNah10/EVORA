import { StyleSheet, View } from 'react-native';
import { colors, radius, spacing } from '../../theme';
import { AppBadge } from '../ui/AppBadge';
import { AppText } from '../ui/AppText';

export interface OfflineBannerProps {
  isOnline: boolean;
  lastSyncedLabel?: string | null;
}

export function OfflineBanner({ isOnline, lastSyncedLabel }: OfflineBannerProps) {
  if (isOnline) {
    return null;
  }

  return (
    <View style={styles.banner} accessibilityRole="text">
      <AppBadge label="Offline · Cached Data" tone="warning" />
      <AppText variant="caption" color={colors.text.secondary}>
        {lastSyncedLabel
          ? `Working from SQLite cache (${lastSyncedLabel}). Pending edits stay queued.`
          : 'Working from local SQLite store. Writes queue safely until reconnect.'}
      </AppText>
    </View>
  );
}

const styles = StyleSheet.create({
  banner: {
    backgroundColor: colors.semanticSurface.warning,
    borderColor: colors.background.border,
    borderWidth: 1,
    borderRadius: radius.md,
    padding: spacing.md,
    gap: spacing.xs,
    marginBottom: spacing.md,
  },
});
