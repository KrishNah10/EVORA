import { useState } from 'react';
import {
  Platform,
  ScrollView,
  StatusBar,
  StyleSheet,
  View,
} from 'react-native';
import { AppBadge, AppButton, AppCard, AppText } from '../components/ui';
import { colors, layout, spacing } from '../theme';

const ANDROID_TOP_INSET =
  Platform.OS === 'android' ? (StatusBar.currentHeight ?? 0) : 0;

/**
 * EVORA Phase 1 Step 1 Design System showcase and foundation status screen.
 */
export function StatusScreen() {
  const [acknowledged, setAcknowledged] = useState(false);

  return (
    <ScrollView
      style={styles.screen}
      contentContainerStyle={styles.scrollContent}
      contentInsetAdjustmentBehavior="automatic"
      bounces={false}
      showsVerticalScrollIndicator={false}
    >
      <View style={styles.content}>
        <View style={styles.header}>
          <AppText variant="caption" color={colors.brand.primary}>
            EVORA · ELECTRIC MOBILITY
          </AppText>
          <AppText variant="display" style={styles.heading}>
            Welcome to EVORA
          </AppText>
          <AppText variant="body" color={colors.text.secondary}>
            Offline-First Agentic EV Journey Planner
          </AppText>
        </View>

        <AppCard padding="lg" elevated style={styles.card}>
          <View style={styles.cardHeader}>
            <AppText variant="h3">System Foundation</AppText>
            <AppBadge label="Foundation Ready" tone="success" />
          </View>

          <AppText variant="bodySmall" color={colors.text.secondary}>
            Design system tokens and core UI primitives are active. Navigation,
            offline maps, and EV routing modules will be layered in upcoming
            steps.
          </AppText>

          <View style={styles.divider} />

          <View style={styles.metaRow}>
            <AppText variant="caption" color={colors.text.secondary}>
              ENVIRONMENT
            </AppText>
            <AppText variant="bodySmall" color={colors.text.primary}>
              Expo · TypeScript · Design System v1
            </AppText>
          </View>
        </AppCard>

        <AppButton
          label={acknowledged ? 'Design System Verified' : 'Continue'}
          variant="primary"
          fullWidth
          onPress={() => setAcknowledged((prev) => !prev)}
        />
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
    backgroundColor: colors.background.background,
  },
  scrollContent: {
    flexGrow: 1,
    justifyContent: 'center',
    paddingHorizontal: layout.screenHorizontalPadding,
    paddingTop: ANDROID_TOP_INSET + spacing.xxl,
    paddingBottom: spacing.xxl,
  },
  content: {
    width: '100%',
    maxWidth: layout.maxContentWidth,
    alignSelf: 'center',
    gap: spacing.xl,
  },
  header: {
    gap: spacing.sm,
  },
  heading: {
    marginTop: spacing.xs,
  },
  card: {
    gap: spacing.md,
  },
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.sm,
    flexWrap: 'wrap',
  },
  divider: {
    height: 1,
    backgroundColor: colors.background.border,
  },
  metaRow: {
    gap: spacing.xs,
  },
});
