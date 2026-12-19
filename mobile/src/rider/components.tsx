import { useRef, useState, type PropsWithChildren, type ReactNode } from 'react';
import { Pressable, RefreshControl, ScrollView, View, type ViewStyle } from 'react-native';
import { IconButton } from 'react-native-paper';
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons';
import { SafeAreaView } from 'react-native-safe-area-context';
import { router } from 'expo-router';
import type { RiderWorkspaceData, TicketRequest } from '@fleetech/shared/api/riderWorkspace';
import { formatDate, rupeesWithSymbol } from '@fleetech/shared/format';
import { radius, type StatusTone } from '@fleetech/shared/design/tokens';
import { spacing as s, typeSize, touchTarget } from '@fleetech/shared/design/metrics';
import { RIDER_STATUS_LABEL, RIDER_STATUS_TONE } from '@fleetech/shared/labels';
import { useRiderWorkspace } from './workspace';
import { requestBlockedReason, requestService } from './serviceAvailability';
import { useAppTheme } from '../theme';
import { Button, Failure, FloatingNotification, Heading, Label, Loading, Panel, styles, useButtonOutline } from '../components/ui';

export function RiderPage({ title, children }: { title: string; children: (data: RiderWorkspaceData) => ReactNode }) {
  const query = useRiderWorkspace();
  const { colors, mode, toggle } = useAppTheme();
  const outline = useButtonOutline();
  // Only a pull the rider made shows the spinner. Background refreshes (open-job
  // polling, returning to the app) update the page silently; tying the spinner to
  // isRefetching made every one of them look like the app reloading.
  const [pulling, setPulling] = useState(false);
  const pull = () => { setPulling(true); void query.refetch().finally(() => setPulling(false)); };
  return <SafeAreaView edges={['top']} style={{ flex: 1, backgroundColor: colors.base.bg }}>
    <ScrollView contentContainerStyle={styles.page} refreshControl={<RefreshControl tintColor={colors.base.accent}
      refreshing={pulling} onRefresh={pull} />}>
      <View style={styles.row}><View style={{ flex: 1 }}><Heading section="My rental" title={title} /></View>
        <IconButton mode="outlined" style={outline} accessibilityLabel={mode === 'dark' ? 'Switch to Saffron Day' : 'Switch to Nocturne Night'}
          icon={mode === 'dark' ? 'white-balance-sunny' : 'moon-waning-crescent'} onPress={toggle} /></View>
      {query.isPending && <Loading message="Loading your rental…" />}
      {/* A failed background refresh keeps the last good details on screen instead of swapping the page. */}
      {query.error && (query.data
        ? <Label accessibilityRole="alert" style={{ fontSize: typeSize.caption, color: colors.status.bad.fg }}>
          Could not refresh. Showing your last loaded details. Pull down to try again.</Label>
        : <Failure error={query.error} retry={() => void query.refetch()} />)}
      {query.data && children(query.data)}
    </ScrollView>
  </SafeAreaView>;
}
export function RiderPanel({ title, children, style }: PropsWithChildren<{ title: string; style?: ViewStyle }>) {
  const { colors } = useAppTheme();
  return <Panel style={style}><Label accessibilityRole="header" style={{ fontSize: typeSize.overline, letterSpacing: 1.2, color: colors.neutral[500] }}>{title.toUpperCase()}</Label>{children}</Panel>;
}
export function InfoRows({ items }: { items: { label: string; value: ReactNode }[] }) {
  const { colors } = useAppTheme();
  return <View style={{ gap: s.md }}>{items.map(item => <View key={item.label} style={[styles.row, { alignItems: 'flex-start' }]}>
    <Label style={{ flex: 1, color: colors.neutral[400], fontSize: typeSize.small }}>{item.label}</Label>
    <Label selectable style={{ flex: 1, textAlign: 'right', fontSize: typeSize.small }}>{item.value ?? 'Not recorded'}</Label>
  </View>)}</View>;
}
export function Badge({ label, tone = 'neutral' }: { label: string; tone?: StatusTone }) {
  const { colors } = useAppTheme();
  return <Label style={{ alignSelf: 'flex-start', color: colors.status[tone].fg, backgroundColor: colors.status[tone].bg,
    fontSize: typeSize.caption, paddingVertical: s.xs, paddingHorizontal: s.sm, borderRadius: radius.sm }}>{label}</Label>;
}
export function MyVehicleCard({ data }: { data: RiderWorkspaceData }) {
  const { colors } = useAppTheme();
  return <RiderPanel title="My vehicle"><Badge label={RIDER_STATUS_LABEL[data.rider.status]} tone={RIDER_STATUS_TONE[data.rider.status]} />
    {data.vehicle && data.rider.currentVehicleId ? <>
      <Label style={{ fontSize: typeSize.title, fontFamily: 'InterMedium' }}>{data.rider.currentVehicleId}</Label>
      <Label style={{ color: colors.neutral[400] }}>{data.vehicle.model}{data.vehicle.registration ? ` · ${data.vehicle.registration}` : ''}</Label>
      <Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{data.vehicle.hub} · {data.vehicle.battery}</Label>
    </> : <Label>You have no vehicle assigned.</Label>}
  </RiderPanel>;
}
export function RentSummary({ data }: { data: RiderWorkspaceData }) {
  const { colors } = useAppTheme();
  const detailStyle: ViewStyle = { flexGrow: 1, flexBasis: touchTarget * 2, gap: s.xs };
  return <RiderPanel title="Rider dues" style={{ borderRadius: radius.lg }}>
    <View style={[styles.row, { alignItems: 'flex-start' }]}>
      <View style={{ flex: 1, gap: s.xs }}>
        <Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{data.balance < 0 ? 'Credit' : 'Current due'}</Label>
        <Label selectable style={{ fontSize: typeSize.stat, lineHeight: typeSize.stat * 1.2, fontFamily: 'InterSemiBold' }}>
          {rupeesWithSymbol(Math.abs(data.balance))}
        </Label>
      </View>
      {data.balance <= 0 && <Badge label="Paid" tone="good" />}
    </View>
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', columnGap: s.lg, rowGap: s.md,
      padding: s.lg, borderRadius: radius.lg, backgroundColor: colors.base.bg }}>
      <View style={detailStyle}>
        <Label style={{ fontSize: typeSize.small, color: colors.neutral[400] }}>Weekly dues</Label>
        <Label selectable style={{ fontSize: typeSize.h5, fontFamily: 'InterSemiBold' }}>{rupeesWithSymbol(data.rider.planAmount)}</Label>
      </View>
      <View style={detailStyle}>
        <Label style={{ fontSize: typeSize.small, color: colors.neutral[400] }}>Next billing date</Label>
        <Label style={{ fontSize: typeSize.h5, fontFamily: 'InterSemiBold' }}>{data.nextDue ? formatDate(data.nextDue) : 'No scheduled date'}</Label>
      </View>
    </View>
  </RiderPanel>;
}
type ActionIcon = React.ComponentProps<typeof MaterialCommunityIcons>['name'];
export function RiderAction({ title, description, icon, tone = 'neutral', disabled = false, onPress, onBlockedPress }: {
  title: string; description: string; icon: ActionIcon; tone?: StatusTone; disabled?: boolean; onPress: () => void; onBlockedPress?: () => void;
}) {
  const { colors } = useAppTheme();
  const outline = useButtonOutline();
  return <Pressable accessibilityRole="button" accessibilityLabel={title} accessibilityState={{ disabled }}
    accessibilityHint={disabled ? 'Tap to hear why this action is unavailable' : undefined}
    disabled={disabled && !onBlockedPress} onPress={disabled ? onBlockedPress : onPress} style={({ pressed }) => ({
    minHeight: touchTarget + s.xl, flexDirection: 'row', alignItems: 'center', gap: s.md, padding: s.md,
    ...outline,
    backgroundColor: pressed ? colors.base.raised : undefined,
  })}>
    <View style={{ padding: s.sm }}>
      <MaterialCommunityIcons name={icon} size={s.xl} color={disabled ? colors.neutral[500] : colors.status[tone].fg} /></View>
    <View style={{ flex: 1 }}><Label style={{ fontSize: typeSize.small, fontFamily: 'InterSemiBold' }}>{title}</Label>
      <Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{description}</Label></View>
    <MaterialCommunityIcons name={disabled ? 'lock-outline' : 'chevron-right'} size={s.xl} color={colors.neutral[500]} />
  </Pressable>;
}
export function ServiceActions({ data }: { data: RiderWorkspaceData }) {
  const [notification, setNotification] = useState<{ message: string; sequence: number } | null>(null);
  const sequence = useRef(0);
  const blocked = requestBlockedReason(data);
  function request(kind: TicketRequest['type']) {
    requestService(data, kind, message => {
      setNotification({ message, sequence: ++sequence.current });
    }, availableKind => router.push({ pathname: '/request/[kind]', params: { kind: availableKind } }));
  }
  return <View style={{ gap: s.sm }}>
    <RiderAction title="Raise service ticket" description="Schedule maintenance or report an issue"
      disabled={!!blocked} icon="wrench-outline" tone="accent" onPress={() => request('SERVICE')} onBlockedPress={() => request('SERVICE')} />
    <RiderAction title="Roadside assistance" description="Towing, battery or tyre help"
      disabled={!!blocked} icon="lifebuoy" tone="caution" onPress={() => request('RSA')} onBlockedPress={() => request('RSA')} />
    {notification && <FloatingNotification key={notification.sequence} message={notification.message} onDismiss={() => setNotification(null)} />}
  </View>;
}
export function PageButtons({ page, totalPages, onPage }: { page: number; totalPages: number; onPage: (page: number) => void }) {
  return <View style={{ gap: s.sm }}><Label style={{ textAlign: 'center', fontSize: typeSize.caption }}>Page {page + 1} of {Math.max(1, totalPages)}</Label>
    <View style={styles.row}>{page > 0 ? <Button onPress={() => onPage(page - 1)}>Previous</Button> : <View />}
      {page + 1 < totalPages && <Button onPress={() => onPage(page + 1)}>Next</Button>}</View>
  </View>;
}
