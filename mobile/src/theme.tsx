import { createContext, useContext, useState, type PropsWithChildren } from 'react';
import { MD3DarkTheme, MD3LightTheme, PaperProvider } from 'react-native-paper';
import { schemes } from '@fleetech/shared/design/tokens';

type Mode = 'dark' | 'light';
const ThemeContext = createContext({ mode: 'dark' as Mode, toggle: () => {} });
export function ThemeProvider({ children }: PropsWithChildren) {
  const [mode, setMode] = useState<Mode>('dark');
  const c = schemes[mode];
  const initial = mode === 'dark' ? MD3DarkTheme : MD3LightTheme;
  const theme = {
    ...initial,
    colors: { ...initial.colors, primary: c.base.accent, onPrimary: c.base.onFill,
      background: c.base.bg, surface: c.base.surface, surfaceVariant: c.base.raised,
      onSurface: c.base.text, onSurfaceVariant: c.neutral[400], outline: c.base.divider,
      outlineVariant: c.base.divider, primaryContainer: c.status.accent.bg,
      onPrimaryContainer: c.status.accent.fg, secondaryContainer: c.status.neutral.bg,
      onSecondaryContainer: c.status.neutral.fg,
      error: c.status.bad.fg },
    fonts: Object.fromEntries(Object.entries(initial.fonts).map(([name, value]) => [name, { ...value, fontFamily: 'Inter' }])) as typeof initial.fonts,
  };
  return <ThemeContext.Provider value={{ mode, toggle: () => setMode(v => v === 'dark' ? 'light' : 'dark') }}>
    <PaperProvider theme={theme}>{children}</PaperProvider>
  </ThemeContext.Provider>;
}
export function useAppTheme() {
  const value = useContext(ThemeContext);
  return { ...value, colors: schemes[value.mode] };
}
