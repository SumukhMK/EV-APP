import { Redirect, Tabs } from 'expo-router';
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons';
import { useSession } from '../../src/session/SessionProvider';
import { hasRiderAccess } from '../../src/session/access';
import { useAppTheme } from '../../src/theme';
import { Loading } from '../../src/components/ui';
import { typeSize } from '@fleetech/shared/design/metrics';
import { useRiderWorkspace } from '../../src/rider/workspace';

export default function RiderLayout() {
  const { user, restoring } = useSession();
  const { colors } = useAppTheme();
  // One observer refreshes open-job status; all tabs share its cached response.
  useRiderWorkspace({ watchServiceStatus: true });
  if (restoring) return <Loading />;
  if (!hasRiderAccess(user?.role)) return <Redirect href="/" />;
  return <Tabs screenOptions={{ headerShown: false, tabBarActiveTintColor: colors.base.accent,
    tabBarInactiveTintColor: colors.neutral[400], tabBarLabelStyle: { fontFamily: 'Inter', fontSize: typeSize.overline },
    sceneStyle: { backgroundColor: colors.base.bg }, tabBarStyle: { backgroundColor: colors.base.surface, borderTopColor: colors.base.divider } }}>
    <Tabs.Screen name="index" options={{ title: 'Home', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="home-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="vehicle" options={{ title: 'My Vehicle', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="motorbike" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="service" options={{ title: 'Service', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="wrench-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="payments" options={{ title: 'Payments', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="receipt-text-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="profile" options={{ title: 'Profile', tabBarIcon: ({ focused, size }) => <MaterialCommunityIcons name="account-outline" size={size} color={focused ? colors.base.accent : colors.neutral[400]} /> }} />
  </Tabs>;
}
