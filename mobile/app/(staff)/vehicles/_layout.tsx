import { Stack } from 'expo-router';
import { useAppTheme } from '../../../src/theme';
export default function VehicleLayout() {
  const { colors } = useAppTheme();
  return <Stack screenOptions={{ headerStyle: { backgroundColor: colors.base.surface }, headerTintColor: colors.base.text,
    headerTitleStyle: { fontFamily: 'Inter' }, contentStyle: { backgroundColor: colors.base.bg } }}>
    <Stack.Screen name="index" options={{ headerShown: false }} />
    <Stack.Screen name="[id]" options={{ title: 'Vehicle details' }} />
  </Stack>;
}
