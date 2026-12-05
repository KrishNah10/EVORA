import type { ReactNode } from 'react';
import {
  Text,
  type StyleProp,
  type TextProps,
  type TextStyle,
} from 'react-native';
import { colors, typography, type TypographyVariant } from '../../theme';

export interface AppTextProps extends TextProps {
  variant?: TypographyVariant;
  color?: string;
  align?: TextStyle['textAlign'];
  style?: StyleProp<TextStyle>;
  children: ReactNode;
}

/**
 * Reusable typography component backed by EVORA typography and color tokens.
 */
export function AppText({
  variant = 'body',
  color = colors.text.primary,
  align,
  style,
  children,
  ...rest
}: AppTextProps) {
  return (
    <Text
      {...rest}
      style={[
        typography[variant],
        { color },
        align !== undefined ? { textAlign: align } : undefined,
        style,
      ]}
    >
      {children}
    </Text>
  );
}
