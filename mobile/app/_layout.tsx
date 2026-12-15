import { useEffect } from 'react';
import { AppState } from 'react-native';
import { Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { QueryClient, QueryClientProvider, focusManager } from '@tanstack/react-query';
import { useFonts } from 'expo-font';
import { Inter_400Regular } from '@expo-google-fonts/inter/400Regular';
import { Inter_500Medium } from '@expo-google-fonts/inter/500Medium';
import { Inter_600SemiBold } from '@expo-google-fonts/inter/600SemiBold';
import { ThemeProvider, useAppTheme } from '../src/theme';
import { SessionProvider, useSession } from '../src/session/SessionProvider';
import { hasRiderAccess } from '../src/session/access';
import { Loading, Label } from '../src/components/ui';

const cache = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: 30_000 }, mutations: { retry: false } } });
export default function RootLayout() {
  const [loaded, error] = useFonts({ Inter: Inter_400Regular, InterMedium: Inter_500Medium, InterSemiBold: Inter_600SemiBold });
  useEffect(() => {
    const subscription = AppState.addEventListener('change', state => focusManager.setFocused(state === 'active'));
    return () => subscription.remove();
  }, []);
  return <SafeAreaProvider><QueryClientProvider client={cache}><ThemeProvider>
    {error ? <Label>Could not load the app fonts. Restart the app to try again.</Label> : !loaded ? <Loading message="Opening FleeTech…" />
      : <SessionProvider><Navigation /></SessionProvider>}
  </ThemeProvider></QueryClientProvider></SafeAreaProvider>;
}
function Navigation() {
  const { colors, mode } = useAppTheme();
  const { user, restoring } = useSession();
  if (restoring) return <Loading message="Restoring your session…" />;
  return <><StatusBar style={mode === 'dark' ? 'light' : 'dark'} />
    <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: colors.base.bg } }}>
      <Stack.Screen name="index" />
      <Stack.Protected guard={hasRiderAccess(user?.role)}>
        <Stack.Screen name="(rider)" /><Stack.Screen name="request" options={{ presentation: 'modal' }} />
        <Stack.Screen name="request/[kind]" options={{ presentation: 'modal' }} />
      </Stack.Protected>
      <Stack.Protected guard={false}><Stack.Screen name="(staff)" /></Stack.Protected>
    </Stack></>;
}
