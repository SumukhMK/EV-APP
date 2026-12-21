import { useEffect, useRef } from 'react';
import { BackHandler, Platform, ToastAndroid } from 'react-native';
import { Redirect, Tabs, useRouter } from 'expo-router';
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useSession } from '../../src/session/SessionProvider';
import { hasRiderAccess } from '../../src/session/access';
import { useAppTheme } from '../../src/theme';
import { Loading } from '../../src/components/ui';
import { spacing as s, touchTarget, typeSize } from '@fleetech/shared/design/metrics';
import { useRiderWorkspace } from '../../src/rider/workspace';
import { createExitGuard } from '../../src/navigation/exitGuard';

export default function RiderLayout() {
  const { user, restoring } = useSession();
  const { colors } = useAppTheme();
  const insets = useSafeAreaInsets();
  // One observer refreshes open-job status; all tabs share its cached response.
  useRiderWorkspace({ watchServiceStatus: true });
  useBackToExit();
  if (restoring) return <Loading />;
  if (!hasRiderAccess(user?.role)) return <Redirect href="/" />;
  return <Tabs backBehavior="history" screenOptions={{ headerShown: false, tabBarActiveTintColor: colors.base.accent,
    tabBarInactiveTintColor: colors.neutral[400], tabBarLabelStyle: { fontFamily: 'Inter', fontSize: typeSize.overline },
    sceneStyle: { backgroundColor: colors.base.bg }, tabBarStyle: {
      backgroundColor: colors.base.surface, borderTopColor: colors.base.divider,
      // Keep a full touch target above the phone's gesture bar or navigation buttons.
      height: touchTarget + s.sm * 2 + insets.bottom,
      paddingTop: s.sm, paddingBottom: insets.bottom + s.sm,
    } }}>
    <Tabs.Screen name="index" options={{ title: 'Home', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="home-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="vehicle" options={{ title: 'My Vehicle', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="motorbike" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="service" options={{ title: 'Service', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="wrench-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="payments" options={{ title: 'Payments', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="receipt-text-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="profile" options={{ title: 'Profile', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="account-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
  </Tabs>;
}

/**
 * Back walks the tabs the rider visited; only when there is nowhere left to go
 * does it ask for a second press before closing the app.
 */
function useBackToExit() {
  const router = useRouter();
  const guard = useRef(createExitGuard());
  useEffect(() => {
    if (Platform.OS !== 'android') return;
    const subscription = BackHandler.addEventListener('hardwareBackPress', () => {
      if (router.canGoBack()) return false;
      if (guard.current.press() === 'exit') return false;
      ToastAndroid.show('Press back again to exit', ToastAndroid.SHORT);
      return true;
    });
    return () => subscription.remove();
  }, [router]);
}
