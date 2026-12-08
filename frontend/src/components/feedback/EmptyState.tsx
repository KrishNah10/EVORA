import { StyleSheet } from 'react-native';
import { colors, spacing } from '../../theme';
import { AppBadge } from '../ui/AppBadge';
import { AppButton } from '../ui/AppButton';
import { AppCard } from '../ui/AppCard';
import { AppText } from '../ui/AppText';

export interface EmptyStateProps {
  title: string;
  description: string;
  actionLabel?: string;
  onAction?: () => void;
}

export function EmptyState({
  title,
  description,
  actionLabel,
  onAction,
}: EmptyStateProps) {
  return (
    <AppCard padding="lg" style={styles.card}>
      <AppBadge label="No Data" tone="info" />
      <AppText variant="h3">{title}</AppText>
      <AppText variant="bodySmall" color={colors.text.secondary}>
        {description}
      </AppText>
      {actionLabel && onAction ? (
        <AppButton label={actionLabel} variant="secondary" onPress={onAction} />
      ) : null}
    </AppCard>
  );
}

const styles = StyleSheet.create({
  card: {
    gap: spacing.sm,
    marginVertical: spacing.sm,
  },
});
