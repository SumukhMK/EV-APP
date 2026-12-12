import { useEffect, useState } from 'react';
import { FlatList, Pressable, RefreshControl, ScrollView, View } from 'react-native';
import { Chip, Searchbar } from 'react-native-paper';
import { SafeAreaView } from 'react-native-safe-area-context';
import { router, useLocalSearchParams } from 'expo-router';
import { useQuery } from '@tanstack/react-query';
import { VEHICLE_STATES, type VehicleState } from '@fleetech/shared/types';
import { VEHICLE_STATE_LABEL } from '@fleetech/shared/labels';
import { formatNumber } from '@fleetech/shared/format';
import { spacing as s, typeSize, touchTarget } from '@fleetech/shared/design/metrics';
import { radius } from '@fleetech/shared/design/tokens';
import { vehicles } from '../../../src/api';
import { useAppTheme } from '../../../src/theme';
import { Button, Failure, Heading, Label, Loading, StateBadge, styles } from '../../../src/components/ui';

export default function VehicleListRoute() {
  const { vehicleState } = useLocalSearchParams<{ vehicleState?: string }>();
  const selected = VEHICLE_STATES.find(value => value === vehicleState);
  // A dashboard link remounts the list, including its paging/search state.
  return <VehicleList key={selected ?? 'ALL'} initialState={selected} />;
}
function VehicleList({ initialState }: { initialState?: VehicleState }) {
  const { colors } = useAppTheme();
  const [search, setSearch] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const [state, setState] = useState<VehicleState | undefined>(initialState);
  useEffect(() => {
    const timer = setTimeout(() => { setQ(search.trim()); setPage(0); }, 250);
    return () => clearTimeout(timer);
  }, [search]);
  const list = useQuery({ queryKey: ['vehicles', { q, state, page }], queryFn: () => vehicles.listVehicles({ q, state, page, size: 12 }) });
  const facets = useQuery({ queryKey: ['vehicles', 'facets', q], queryFn: () => vehicles.vehicleFacets({ q }) });
  const data = list.data;
  return <SafeAreaView edges={['top']} style={{ flex: 1 }}>
    <FlatList data={data?.content ?? []} keyExtractor={item => item.id} keyboardShouldPersistTaps="handled"
      contentContainerStyle={styles.page}
      refreshControl={<RefreshControl refreshing={list.isRefetching} onRefresh={() => { void list.refetch(); void facets.refetch(); }} tintColor={colors.base.accent} />}
      ListHeaderComponent={<View style={{ gap: s.lg }}><Heading section="Fleet" title="Vehicles" />
        <Searchbar value={search} onChangeText={setSearch} placeholder="Search ID, chassis or rider" accessibilityLabel="Search vehicles"
          inputStyle={{ fontFamily: 'Inter', fontSize: typeSize.small }} style={{ borderRadius: radius.md, backgroundColor: colors.base.raised }} />
        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: s.sm, paddingBottom: s.xs, minHeight: touchTarget }}>
          <Chip selected={!state} onPress={() => { setState(undefined); setPage(0); }}>All</Chip>
          {VEHICLE_STATES.map(value => <Chip key={value} selected={state === value} onPress={() => { setState(value); setPage(0); }}>
            {VEHICLE_STATE_LABEL[value]}{facets.data?.find(f => f.value === value) ? ` · ${formatNumber(facets.data.find(f => f.value === value)!.count)}` : ''}
          </Chip>)}
        </ScrollView>
        {facets.error && <Failure error={facets.error} retry={() => void facets.refetch()} />}
        {list.error && <Failure error={list.error} retry={() => void list.refetch()} />}
      </View>}
      ListEmptyComponent={list.isPending ? <Loading message="Loading vehicles…" /> : !list.error ? <View style={styles.notice}>
        <Label>No vehicles found</Label><Label>Try a different search or state.</Label></View> : undefined}
      renderItem={({ item }) => <Pressable accessibilityRole="button" accessibilityLabel={`${item.id}, ${VEHICLE_STATE_LABEL[item.state]}, ${item.currentRiderName ?? 'No rider'}`}
        onPress={() => router.push({ pathname: '/(staff)/vehicles/[id]', params: { id: item.id } })}
        style={({ pressed }) => ({ borderWidth: 1, borderColor: colors.base.divider, borderRadius: radius.md, minHeight: touchTarget * 2,
          backgroundColor: pressed ? colors.base.raised : colors.base.surface, padding: s.md, gap: s.sm })}>
        <View style={styles.row}><Label style={{ flex: 1, color: colors.base.accent, fontFamily: 'InterMedium' }}>{item.id}</Label><StateBadge state={item.state} /></View>
        <Label style={{ color: colors.neutral[400], fontSize: typeSize.small }}>{item.currentRiderName ?? 'No rider assigned'}</Label>
      </Pressable>}
      ItemSeparatorComponent={() => <View style={{ height: s.sm }} />}
      ListFooterComponent={data ? <View style={{ gap: s.sm, paddingTop: s.lg }}>
        <Label style={{ textAlign: 'center', color: colors.neutral[400], fontSize: typeSize.caption }}>{formatNumber(data.totalElements)} vehicles · Page {page + 1} of {Math.max(1, data.totalPages)}</Label>
        <View style={styles.row}>{page > 0 ? <Button onPress={() => setPage(p => p - 1)}>Previous</Button> : <View />}
          {page + 1 < data.totalPages && <Button onPress={() => setPage(p => p + 1)}>Next</Button>}</View>
      </View> : undefined} />
  </SafeAreaView>;
}
