import { Pressable, RefreshControl, ScrollView, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { router } from 'expo-router';
import { useQuery } from '@tanstack/react-query';
import { dashboard } from '../../src/api';
import { useSession } from '../../src/session/SessionProvider';
import { useAppTheme } from '../../src/theme';
import { Failure, Heading, Label, Loading, Panel, styles } from '../../src/components/ui';
import { formatNumber, rupeesWithSymbol } from '@fleetech/shared/format';
import { canCollectPayments } from '@fleetech/shared/roles';
import { bandFor, radius } from '@fleetech/shared/design/tokens';
import { spacing as s, typeSize, touchTarget } from '@fleetech/shared/design/metrics';
import type { VehicleState } from '@fleetech/shared/types';
import { vehicleListLink } from '../../src/navigation/vehicles';

export default function Dashboard() {
  const { user } = useSession();
  const { colors } = useAppTheme();
  const summary = useQuery({ queryKey: ['dashboard', 'summary'], queryFn: dashboard.getFleetSummary });
  const hubs = useQuery({ queryKey: ['dashboard', 'hubs'], queryFn: dashboard.getHubUtilisation });
  const deployments = useQuery({ queryKey: ['dashboard', 'deployments'], queryFn: dashboard.getMonthlyDeployments });
  const refresh = () => { void summary.refetch(); void hubs.refetch(); void deployments.refetch(); };
  const data = summary.data;
  const tiles: { label: string; value: number; state?: VehicleState }[] = data ? [
    { label: 'Total fleet', value: data.totalFleet }, { label: 'Active', value: data.deployed, state: 'DEPLOYED' },
    { label: 'Ready to Deploy', value: data.readyToDeploy, state: 'READY_TO_DEPLOY' },
    { label: 'In Service', value: data.underRepair, state: 'UNDER_REPAIR' },
    { label: 'Quality Check', value: data.qcPending, state: 'QC_PENDING' },
    { label: 'Recovery', value: data.recovery, state: 'RECOVERY' },
  ] : [];
  const peak = Math.max(1, ...(deployments.data ?? []).map(item => item.count));
  return <SafeAreaView edges={['top']} style={{ flex: 1 }}><ScrollView contentContainerStyle={styles.page}
    refreshControl={<RefreshControl refreshing={summary.isRefetching || hubs.isRefetching || deployments.isRefetching} onRefresh={refresh} tintColor={colors.base.accent} />}>
    <Heading section="Operations" title="Dashboard" />
    <Label style={{ color: colors.neutral[400] }}>{user?.tenantName}</Label>
    {summary.isPending ? <Loading message="Loading fleet summary…" /> : summary.error ? <Failure error={summary.error} retry={refresh} /> : <>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: s.sm }}>
        {tiles.map(tile => <Pressable key={tile.label} accessibilityRole="button" accessibilityLabel={`${tile.label}, ${formatNumber(tile.value)}. View vehicles`}
          onPress={() => router.push(vehicleListLink(tile.state))}
          style={({ pressed }) => ({ width: '48%', flexGrow: 1, minHeight: touchTarget * 2, padding: s.md,
            backgroundColor: pressed ? colors.base.raised : colors.base.surface, borderColor: colors.base.divider, borderWidth: 1, borderRadius: radius.md })}>
          <Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{tile.label}</Label>
          <Label style={{ fontSize: typeSize.stat, lineHeight: typeSize.stat * 1.3 }}>{formatNumber(tile.value)}</Label>
        </Pressable>)}
      </View>
      {data && user && canCollectPayments(user.role) && <Panel><Label>Riders behind on rent</Label>
        <Label style={{ color: colors.status.bad.fg }}>{formatNumber(data.overdueRiders)} riders · {rupeesWithSymbol(data.overdueValue)} outstanding</Label></Panel>}
    </>}
    <Panel><Heading section="Fleet activity" title="Monthly deployments" />
      {deployments.isPending ? <Loading /> : deployments.error ? <Failure error={deployments.error} retry={() => void deployments.refetch()} />
        : deployments.data?.length ? <ScrollView horizontal showsHorizontalScrollIndicator>
          <View style={{ flexDirection: 'row', alignItems: 'flex-end', gap: s.md, minHeight: touchTarget * 4 }}>
            {deployments.data.map(item => <View key={item.month} accessible accessibilityLabel={`${item.month}: ${formatNumber(item.count)} deployments`}
              style={{ width: touchTarget, alignItems: 'center', gap: s.xs }}>
              <Label style={{ fontSize: typeSize.caption }}>{formatNumber(item.count)}</Label>
              <View style={{ height: Math.max(s.xs, item.count / peak * touchTarget * 2), width: s.xl, backgroundColor: colors.base.accent, borderRadius: radius.sm }} />
              <Label style={{ fontSize: typeSize.overline }}>{item.month}</Label>
            </View>)}
          </View>
        </ScrollView> : <Label>No deployments in this period.</Label>}
    </Panel>
    <Panel><Heading section="Fleet distribution" title="Hub utilisation" />
      {hubs.isPending ? <Loading /> : hubs.error ? <Failure error={hubs.error} retry={() => void hubs.refetch()} />
        : hubs.data?.length ? hubs.data.map(hub => <View key={hub.hub} style={{ gap: s.sm }}>
          <View style={styles.row}><Label style={{ flex: 1 }}>{hub.hub}</Label><Label>{formatNumber(hub.percent)}%</Label></View>
          <View accessibilityLabel={`${hub.hub}, ${hub.percent}% deployed`} style={{ height: s.sm, backgroundColor: colors.base.raised, borderRadius: radius.sm }}>
            <View style={{ width: `${Math.max(0, Math.min(100, hub.percent))}%`, height: s.sm, backgroundColor: colors.scale[bandFor(hub.percent)].bar, borderRadius: radius.sm }} />
          </View><Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{formatNumber(hub.deployed)} of {formatNumber(hub.total)} deployed</Label>
        </View>) : <Label>No hubs to show.</Label>}
    </Panel>
  </ScrollView></SafeAreaView>;
}
