import type { ReactNode } from 'react';
import {
  StyleSheet,
  View,
  type StyleProp,
  type ViewProps,
  type ViewStyle,
} from 'react-native';
import {
  colors,
  layout,
  radius,
  shadows,
  spacing,
  type SpacingToken,
} from '../../theme';

export interface AppCardProps extends ViewProps {
  padding?: SpacingToken | number;
  elevated?: boolean;
  style?: StyleProp<ViewStyle>;
  children: ReactNode;
}

/**
 * Reusable surface container using consistent EVORA card border, radius,
 * and configurable 4-point spacing padding.
 */
export function AppCard({
  padding = layout.cardPadding,
  elevated = false,
  style,
  children,
  ...rest
}: AppCardProps) {
  const resolvedPadding =
    typeof padding === 'number' ? padding : spacing[padding];

  return (
    <View
      {...rest}
      style={[
        styles.base,
        elevated ? styles.elevated : styles.defaultSurface,
        { padding: resolvedPadding },
        style,
      ]}
    >
      {children}
    </View>
  );
}

const styles = StyleSheet.create({
  base: {
    borderRadius: radius.lg,
    borderWidth: 1,
    borderColor: colors.background.border,
  },
  defaultSurface: {
    backgroundColor: colors.background.surface,
    ...shadows.sm,
  },
  elevated: {
    backgroundColor: colors.background.surfaceElevated,
    ...shadows.md,
  },
});
