import type { ViewStyle } from 'react-native';
import { colors } from './colors';

export type ShadowToken = 'none' | 'sm' | 'md';

/**
 * Subtle React Native shadow and Android elevation tokens.
 * Intentionally avoids excessive glow or neon shadow effects.
 */
export const shadows: Record<ShadowToken, ViewStyle> = {
  none: {
    shadowColor: 'transparent',
    shadowOffset: { width: 0, height: 0 },
    shadowOpacity: 0,
    shadowRadius: 0,
    elevation: 0,
  },
  sm: {
    shadowColor: colors.background.background,
    shadowOffset: { width: 0, height: 2 },
    shadowOpacity: 0.35,
    shadowRadius: 4,
    elevation: 2,
  },
  md: {
    shadowColor: colors.background.background,
    shadowOffset: { width: 0, height: 6 },
    shadowOpacity: 0.45,
    shadowRadius: 10,
    elevation: 4,
  },
} as const;
