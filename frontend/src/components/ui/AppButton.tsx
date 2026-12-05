import {
  ActivityIndicator,
  Pressable,
  StyleSheet,
  type PressableProps,
  type StyleProp,
  type TextStyle,
  type ViewStyle,
} from 'react-native';
import { colors, layout, radius, spacing } from '../../theme';
import { AppText } from './AppText';

export type AppButtonVariant = 'primary' | 'secondary';

export interface AppButtonProps
  extends Omit<PressableProps, 'style' | 'children'> {
  label: string;
  variant?: AppButtonVariant;
  disabled?: boolean;
  loading?: boolean;
  fullWidth?: boolean;
  style?: StyleProp<ViewStyle>;
  textStyle?: StyleProp<TextStyle>;
}

/**
 * Accessible EVORA action button supporting primary/secondary variants,
 * disabled state, and loading state.
 */
export function AppButton({
  label,
  variant = 'primary',
  disabled = false,
  loading = false,
  fullWidth = false,
  style,
  textStyle,
  accessibilityLabel,
  ...rest
}: AppButtonProps) {
  const isInactive = disabled || loading;

  const getTextColor = (): string => {
    if (variant === 'primary') {
      return isInactive ? colors.text.secondary : colors.text.inverse;
    }
    return isInactive ? colors.text.disabled : colors.text.primary;
  };

  const textColor = getTextColor();

  return (
    <Pressable
      {...rest}
      disabled={isInactive}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? label}
      accessibilityState={{ disabled: isInactive, busy: loading }}
      style={({ pressed }) => [
        styles.base,
        fullWidth && styles.fullWidth,
        variant === 'primary' ? styles.primary : styles.secondary,
        pressed &&
          !isInactive &&
          (variant === 'primary'
            ? styles.primaryPressed
            : styles.secondaryPressed),
        isInactive &&
          (variant === 'primary'
            ? styles.primaryDisabled
            : styles.secondaryDisabled),
        style,
      ]}
    >
      {loading ? (
        <ActivityIndicator
          size="small"
          color={textColor}
          style={styles.spinner}
        />
      ) : null}
      <AppText variant="button" color={textColor} style={textStyle}>
        {label}
      </AppText>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  base: {
    minHeight: layout.buttonHeight,
    minWidth: layout.minTouchTarget,
    borderRadius: radius.md,
    paddingHorizontal: spacing.xl,
    paddingVertical: spacing.md,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
  },
  fullWidth: {
    width: '100%',
  },
  primary: {
    backgroundColor: colors.brand.primary,
  },
  primaryPressed: {
    backgroundColor: colors.brand.primaryStrong,
  },
  primaryDisabled: {
    backgroundColor: colors.brand.primaryMuted,
  },
  secondary: {
    backgroundColor: colors.background.surfaceElevated,
    borderWidth: 1,
    borderColor: colors.background.border,
  },
  secondaryPressed: {
    backgroundColor: colors.background.surface,
  },
  secondaryDisabled: {
    backgroundColor: colors.background.surface,
    borderColor: colors.background.border,
  },
  spinner: {
    marginRight: spacing.sm,
  },
});
