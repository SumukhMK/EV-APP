import { leaveRequest, useAndroidBack } from '../src/navigation/androidBack';
import { Redirect, useLocalSearchParams } from 'expo-router';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Button, Heading, Label, styles } from '../src/components/ui';
import { requestKind } from '../src/rider/serviceAvailability';

/** Preserve older request links while keeping the type in the canonical route path. */
export default function RequestLink() {
  useAndroidBack(leaveRequest);
  const { kind } = useLocalSearchParams<{ kind?: string | string[] }>();
  const type = requestKind(kind);
  if (type) return <Redirect href={{ pathname: '/request/[kind]', params: { kind: type } }} />;
  return <SafeAreaView style={styles.page}><Heading section="Support" title="Choose a request type" />
    <Label>Open service or roadside assistance from your rental page.</Label><Button onPress={leaveRequest}>Back</Button></SafeAreaView>;
}