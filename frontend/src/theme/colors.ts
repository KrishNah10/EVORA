/**
 * EVORA Brand & Semantic Color Tokens
 *
 * Palette anchored in Midnight Black (#080A08), Frost White (#F5F7F2),
 * and selective Neon Lime Green (#B7FF00) highlights.
 */
export const colors = {
  brand: {
    primary: '#B7FF00',
    primaryStrong: '#A5E600',
    primaryMuted: '#354A00',
  },
  background: {
    background: '#080A08',
    surface: '#111411',
    surfaceElevated: '#1A1E19',
    border: '#30372D',
  },
  text: {
    primary: '#F5F7F2',
    secondary: '#B5BDB0',
    disabled: '#737B70',
    inverse: '#080A08',
  },
  semantic: {
    success: '#B7FF00',
    warning: '#FFC857',
    error: '#FF647C',
    info: '#75BFFF',
  },
  semanticSurface: {
    success: 'rgba(183, 255, 0, 0.12)',
    warning: 'rgba(255, 200, 87, 0.14)',
    error: 'rgba(255, 100, 124, 0.14)',
    info: 'rgba(117, 191, 255, 0.14)',
  },
} as const;

export type Colors = typeof colors;
export type SemanticTone = keyof typeof colors.semantic;
