import {
  StyleSheet,
  View,
  type StyleProp,
  type ViewProps,
  type ViewStyle,
} from 'react-native';
import { colors, radius, spacing, type SemanticTone } from '../../theme';
import { AppText } from './AppText';

export interface AppBadgeProps extends ViewProps {
  label: string;
  tone?: SemanticTone;
  showDot?: boolean;
  style?: StyleProp<ViewStyle>;
}

/**
 * Semantic status pill badge for success, warning, error, and info states.
 */
export function AppBadge({
  label,
  tone = 'info',
  showDot = true,
  style,
  ...rest
}: AppBadgeProps) {
  const toneColor = colors.semantic[tone];
  const surfaceColor = colors.semanticSurface[tone];

  return (
    <View
      {...rest}
      accessibilityRole="text"
      style={[
        styles.badge,
        {
          backgroundColor: surfaceColor,
          borderColor: colors.background.border,
        },
        style,
      ]}
    >
      {showDot ? (
        <View style={[styles.dot, { backgroundColor: toneColor }]} />
      ) : null}
      <AppText variant="caption" color={toneColor}>
        {label}
      </AppText>
    </View>
  );
}

const styles = StyleSheet.create({
  badge: {
    alignSelf: 'flex-start',
    flexDirection: 'row',
    alignItems: 'center',
    borderRadius: radius.pill,
    borderWidth: 1,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.xs,
  },
  dot: {
    width: spacing.sm,
    height: spacing.sm,
    borderRadius: radius.pill,
    marginRight: spacing.sm,
  },
});
