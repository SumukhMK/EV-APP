import { useState } from 'react';
import { Alert } from 'react-native';
import { router } from 'expo-router';
import { paginate } from '@fleetech/shared/api/client';
import { KYC_STATUS_LABEL, KYC_STATUS_TONE, RIDER_STATUS_LABEL, RIDER_STATUS_TONE } from '@fleetech/shared/labels';
import { formatDate, rupeesWithSymbol } from '@fleetech/shared/format';
import { useSession } from '../../src/session/SessionProvider';
import { useAppTheme } from '../../src/theme';
import { Button, Label } from '../../src/components/ui';
import { Badge, InfoRows, PageButtons, RiderPage, RiderPanel } from '../../src/rider/components';

export default function Profile() {
  const { signOut, error } = useSession();
  const { mode, toggle } = useAppTheme();
  const [page, setPage] = useState(0);
  return <RiderPage title="Profile">{data => {
    const rider = data.rider;
    const current = Math.min(page, Math.max(0, Math.ceil(rider.assignments.length / 6) - 1));
    const assignments = paginate(rider.assignments, current, 6);
    return <>
      <RiderPanel title="Personal information"><Badge label={RIDER_STATUS_LABEL[rider.status]} tone={RIDER_STATUS_TONE[rider.status]} />
        <Label>{rider.name}</Label><InfoRows items={[{ label: 'Rider ID', value: rider.id }, { label: 'Phone', value: rider.phone },
          { label: 'Address', value: rider.localAddress || 'Not recorded' }, { label: 'Alternate contact', value: rider.alternateNumber1 || 'Not recorded' }]} />
      </RiderPanel>
      <RiderPanel title="KYC and documents"><Badge label={KYC_STATUS_LABEL[rider.kycStatus]} tone={KYC_STATUS_TONE[rider.kycStatus]} />
        <InfoRows items={[{ label: 'Rental agreement', value: 'No file available' }, { label: 'Handover / PDI', value: 'No file available' },
          { label: 'Deposit held', value: rupeesWithSymbol(rider.depositHeld) }]} /></RiderPanel>
      <RiderPanel title="Rental history"><InfoRows items={[{ label: 'Onboarded', value: formatDate(rider.onboardedOn) }]} />
        {assignments.content.length ? assignments.content.map((item, index) => <InfoRows key={`${item.vehicleId}-${index}`} items={[
          { label: item.vehicleId, value: `${formatDate(item.startedOn)} – ${item.endedOn ? formatDate(item.endedOn) : 'Present'}` },
          { label: 'Duration', value: `${item.days} ${item.days === 1 ? 'day' : 'days'}` },
        ]} />) : <Label>No vehicle handovers recorded.</Label>}
        {assignments.totalElements > 0 && <PageButtons page={current} totalPages={assignments.totalPages} onPage={setPage} />}
      </RiderPanel>
      <RiderPanel title="Help and support"><Button
        onPress={() => router.push('/(rider)/service')}>Service and roadside assistance</Button>
        <Button
          onPress={() => router.push('/(rider)/payments')}>Payment history</Button></RiderPanel>
      <RiderPanel title="Appearance"><Label>{mode === 'dark' ? 'Nocturne Night' : 'Saffron Day'}</Label>
        <Button onPress={toggle}>Switch colour scheme</Button></RiderPanel>
      {error && <Label accessibilityRole="alert">{error}</Label>}
      <Button onPress={() => Alert.alert('Sign out?', 'Your saved login and cached receipts will be cleared from this device.', [
        { text: 'Stay signed in', style: 'cancel' }, { text: 'Sign out', style: 'destructive', onPress: () => void signOut() },
      ])}>Sign out</Button>
    </>;
  }}</RiderPage>;
}
