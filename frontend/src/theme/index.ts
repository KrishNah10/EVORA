import { colors } from './colors';
import { radius } from './radius';
import { shadows } from './shadows';
import { layout, spacing } from './spacing';
import { typography } from './typography';

export const theme = {
  colors,
  typography,
  spacing,
  layout,
  radius,
  shadows,
} as const;

export type Theme = typeof theme;

export { colors, type Colors, type SemanticTone } from './colors';
export { typography, type TypographyVariant } from './typography';
export {
  spacing,
  layout,
  type SpacingToken,
  type LayoutToken,
} from './spacing';
export { radius, type RadiusToken } from './radius';
export { shadows, type ShadowToken } from './shadows';
