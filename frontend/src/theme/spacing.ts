/**
 * EVORA 4-point spacing scale and core layout standards.
 */
export const spacing = {
  xs: 4,
  sm: 8,
  md: 12,
  lg: 16,
  xl: 20,
  xxl: 24,
  xxxl: 32,
  huge: 40,
  massive: 48,
} as const;

export const layout = {
  screenHorizontalPadding: 20,
  cardPadding: 16,
  buttonHeight: 50,
  minTouchTarget: 48,
  maxContentWidth: 420,
} as const;

export type SpacingToken = keyof typeof spacing;
export type LayoutToken = keyof typeof layout;
