import { ActivityIndicator, StyleSheet, View } from 'react-native';
import { colors, spacing } from '../../theme';
import { AppCard } from '../ui/AppCard';
import { AppText } from '../ui/AppText';

export interface LoadingStateProps {
  message?: string;
}

export function LoadingState({ message = 'Loading EVORA data...' }: LoadingStateProps) {
  return (
    <AppCard padding="lg" style={styles.card}>
      <View style={styles.row}>
        <ActivityIndicator size="small" color={colors.brand.primary} />
        <AppText variant="bodySmall" color={colors.text.secondary}>
          {message}
        </AppText>
      </View>
    </AppCard>
  );
}

const styles = StyleSheet.create({
  card: {
    marginVertical: spacing.sm,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
  },
});
