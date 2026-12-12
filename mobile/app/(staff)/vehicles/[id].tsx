import { RefreshControl, ScrollView, Share, View } from 'react-native';
import { useLocalSearchParams } from 'expo-router';
import { useQuery } from '@tanstack/react-query';
import { formatDate, formatDateTime, formatNumber } from '@fleetech/shared/format';
import { VEHICLE_STATE_LABEL } from '@fleetech/shared/labels';
import { spacing as s, typeSize } from '@fleetech/shared/design/metrics';
import { vehicles } from '../../../src/api';
import { useAppTheme } from '../../../src/theme';
import { Button, Failure, Heading, Label, Loading, Panel, StateBadge, styles } from '../../../src/components/ui';
import { useState } from 'react';

export default function VehicleDetail() {
  const { id = '' } = useLocalSearchParams<{ id: string }>();
  const { colors } = useAppTheme();
  const [shareError, setShareError] = useState<string | null>(null);
  const query = useQuery({ queryKey: ['vehicle', id], queryFn: () => vehicles.getVehicle(id), enabled: !!id });
  const vehicle = query.data;
  if (query.isPending) return <Loading message="Loading vehicle…" />;
  if (query.error || !vehicle) return <Failure error={query.error} retry={() => void query.refetch()} />;
  const fields: [string, string | number | null][] = [
    ['Chassis', vehicle.chassisNumber], ['Registration', vehicle.registrationNumber], ['Make', vehicle.make],
    ['Model', vehicle.model], ['Battery type', vehicle.batteryType], ['Battery vendor', vehicle.batteryVendor],
    ['Hub', vehicle.hub], ['Inducted', formatDate(vehicle.inductedOn)],
    ['Odometer', vehicle.odometerKm === null ? null : `${formatNumber(vehicle.odometerKm)} km`],
    ['Motor', vehicle.motorNumber], ['Controller', vehicle.controllerNumber], ['RFID', vehicle.rfidTag], ['IoT', vehicle.iotNumber],
  ];
  return <ScrollView contentContainerStyle={styles.page} refreshControl={<RefreshControl refreshing={query.isRefetching} onRefresh={() => void query.refetch()} tintColor={colors.base.accent} />}>
    <Heading section="Fleet · Vehicle" title={vehicle.id} /><StateBadge state={vehicle.state} />
    <Panel><Heading section="Registry" title="Vehicle details" />
      {fields.map(([label, value]) => <View key={label} style={{ gap: s.xs }}><Label style={{ color: colors.neutral[500], fontSize: typeSize.caption }}>{label}</Label>
        <Label selectable>{value ?? '—'}</Label></View>)}
    </Panel>
    <Panel><Heading section="Assignment" title="Current rider" /><Label>{vehicle.currentRiderName ?? 'No rider assigned'}</Label></Panel>
    <Panel><Heading section="History" title="Lifecycle" />
      {vehicle.lifecycle.length ? vehicle.lifecycle.map((event, index) => <View key={`${event.occurredOn}-${index}`} style={{ gap: s.xs }}>
        <StateBadge state={event.state} /><Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{formatDateTime(event.occurredOn)}</Label>
        {event.note && <Label>{event.note}</Label>}{event.actor && <Label style={{ fontSize: typeSize.caption }}>{event.actor}</Label>}
      </View>) : <Label>No lifecycle events yet.</Label>}
    </Panel>
    <Panel><Heading section="History" title="Assignments" />
      {vehicle.assignments.length ? vehicle.assignments.map((assignment, index) => <View key={`${assignment.riderId}-${index}`} style={{ gap: s.xs }}>
        <Label>{assignment.riderName}</Label><Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>
          {formatDate(assignment.startedOn)} · {assignment.endedOn ? formatDate(assignment.endedOn) : 'Active'}</Label>
      </View>) : <Label>No assignments yet.</Label>}
    </Panel>
    {shareError && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{shareError}</Label>}
    <Button icon="share-variant-outline" mode="outlined" onPress={() => {
      setShareError(null);
      void Share.share({ message: `${vehicle.id}\n${vehicle.make} ${vehicle.model}\n${VEHICLE_STATE_LABEL[vehicle.state]}\n${vehicle.hub}` })
        .catch(() => setShareError('Could not open the share sheet. Please try again.'));
    }}>Share vehicle summary</Button>
  </ScrollView>;
}
