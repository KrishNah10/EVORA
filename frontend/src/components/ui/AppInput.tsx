import { StyleSheet, TextInput, View, type TextInputProps } from 'react-native';
import { colors, layout, radius, spacing } from '../../theme';
import { AppText } from './AppText';

export interface AppInputProps extends TextInputProps {
  label: string;
  helperText?: string;
  errorText?: string;
}

export function AppInput({ label, helperText, errorText, style, ...rest }: AppInputProps) {
  return (
    <View style={styles.container}>
      <AppText variant="caption" color={colors.text.secondary}>
        {label}
      </AppText>
      <TextInput
        placeholderTextColor={colors.text.disabled}
        {...rest}
        style={[
          styles.input,
          errorText ? styles.inputError : undefined,
          style,
        ]}
      />
      {errorText ? (
        <AppText variant="caption" color={colors.semantic.error}>
          {errorText}
        </AppText>
      ) : helperText ? (
        <AppText variant="caption" color={colors.text.secondary}>
          {helperText}
        </AppText>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: spacing.xs,
  },
  input: {
    minHeight: layout.minTouchTarget,
    backgroundColor: colors.background.surfaceElevated,
    borderColor: colors.background.border,
    borderWidth: 1,
    borderRadius: radius.md,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    color: colors.text.primary,
    fontSize: 15,
  },
  inputError: {
    borderColor: colors.semantic.error,
  },
});
