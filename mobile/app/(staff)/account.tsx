import { Alert, ScrollView } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { USER_ROLE_LABEL } from '@fleetech/shared/labels';
import { useSession } from '../../src/session/SessionProvider';
import { useAppTheme } from '../../src/theme';
import { Button, Heading, Label, Panel, styles } from '../../src/components/ui';

export default function Account() {
  const { user, signOut, error } = useSession();
  const { mode, toggle, colors } = useAppTheme();
  return <SafeAreaView edges={['top']} style={{ flex: 1 }}><ScrollView contentContainerStyle={styles.page}>
    <Heading section="FleeTech OS" title="Account" />
    <Panel><Label>{user?.name}</Label><Label>{user?.email}</Label><Label>{user?.tenantName}</Label>
      {user && <Label>{USER_ROLE_LABEL[user.role]}</Label>}
    </Panel>
    <Panel><Label>Appearance</Label><Label>{mode === 'dark' ? 'Nocturne Night' : 'Saffron Day'}</Label>
      <Button onPress={toggle}>Switch colour scheme</Button></Panel>
    {error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{error}</Label>}
    <Button mode="outlined" onPress={() => Alert.alert('Sign out?', 'This clears your saved login from this device.', [
      { text: 'Stay signed in', style: 'cancel' }, { text: 'Sign out', style: 'destructive', onPress: () => void signOut() },
    ])}>Sign out</Button>
  </ScrollView></SafeAreaView>;
}
