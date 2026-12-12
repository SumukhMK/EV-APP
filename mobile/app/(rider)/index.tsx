import { router } from 'expo-router';
import { readableRiderState } from '@fleetech/shared/riderPresentation';
import { useSession } from '../../src/session/SessionProvider';
import { Button, Label } from '../../src/components/ui';
import { MyVehicleCard, RentSummary, RiderAction, RiderPage, RiderPanel, ServiceActions } from '../../src/rider/components';

export default function RiderHome() {
  const { user } = useSession();
  return <RiderPage title={`Welcome, ${user?.name.split(' ')[0] ?? 'rider'}`}>{data => <>
    <MyVehicleCard data={data} /><RentSummary data={data} />
    <RiderPanel title="Quick actions"><Label>Get support, manage your vehicle, or view account details</Label>
      <ServiceActions data={data} />
      <RiderAction title="My Vehicle" description="Your assigned bike and specifications" icon="motorbike" onPress={() => router.push('/(rider)/vehicle')} />
      <RiderAction title="Payments" description="Payment history and receipts" icon="receipt-text-outline" onPress={() => router.push('/(rider)/payments')} />
      <RiderAction title="Profile" description="Your details and preferences" icon="account-outline" onPress={() => router.push('/(rider)/profile')} />
    </RiderPanel>
    <RiderPanel title="Latest service"><Button onPress={() => router.push('/(rider)/service')}>View tickets</Button>
      <Label>{data.tickets[0] ? `${data.tickets[0].id} · ${data.tickets[0].issue || 'Vehicle service'} · ${readableRiderState(data.tickets[0].status)}` : 'You have no service tickets.'}</Label>
    </RiderPanel>
  </>}</RiderPage>;
}
