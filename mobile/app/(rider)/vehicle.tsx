import { useRiderBack } from '../../src/navigation/androidBack';
import { InfoRows, MyVehicleCard, RiderPage, RiderPanel } from '../../src/rider/components';
import { Label } from '../../src/components/ui';

export default function MyVehicle() {
  useRiderBack('/(rider)/vehicle');
  return <RiderPage title="My Vehicle">{data => <><MyVehicleCard data={data} />
    <RiderPanel title="Assigned vehicle">{data.vehicle ? <InfoRows items={[
      { label: 'Vehicle ID', value: data.rider.currentVehicleId }, { label: 'Model', value: data.vehicle.model },
      { label: 'Registration', value: data.vehicle.registration || 'Not recorded' }, { label: 'Hub', value: data.vehicle.hub },
      { label: 'Battery type', value: data.vehicle.battery },
    ]} /> : <Label>You have no vehicle assigned.</Label>}</RiderPanel>
    <RiderPanel title="Vehicle documents"><Label>No vehicle documents are available to view.</Label></RiderPanel>
  </>}</RiderPage>;
}
