import { Redirect, Tabs } from 'expo-router';
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons';
import { useSession } from '../../src/session/SessionProvider';
import { useAppTheme } from '../../src/theme';
import { Loading } from '../../src/components/ui';

export default function StaffLayout() {
  const { user, restoring } = useSession();
  const { colors } = useAppTheme();
  if (restoring) return <Loading />;
  if (!user) return <Redirect href="/" />;
  return <Tabs backBehavior="history" screenOptions={{ headerShown: false, tabBarActiveTintColor: colors.base.accent,
    tabBarInactiveTintColor: colors.neutral[400], sceneStyle: { backgroundColor: colors.base.bg },
    tabBarStyle: { backgroundColor: colors.base.surface, borderTopColor: colors.base.divider } }}>
    <Tabs.Screen name="index" options={{ title: 'Dashboard', tabBarIcon: props => <MaterialCommunityIcons name="view-dashboard-outline" size={props.size} color={props.focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="vehicles" options={{ title: 'Vehicles', tabBarIcon: props => <MaterialCommunityIcons name="motorbike" size={props.size} color={props.focused ? colors.base.accent : colors.neutral[400]} /> }} />
    <Tabs.Screen name="account" options={{ title: 'Account', tabBarIcon: props => <MaterialCommunityIcons name="account-circle-outline" size={props.size} color={props.focused ? colors.base.accent : colors.neutral[400]} /> }} />
  </Tabs>;
}
