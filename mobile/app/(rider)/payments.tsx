import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { ApiError, paginate } from '@fleetech/shared/api/client';
import { failureMessage } from '@fleetech/shared/api/failure';
import type { RiderWorkspaceData } from '@fleetech/shared/api/riderWorkspace';
import { canDownloadRiderReceipt, unavailableReceiptLabel } from '@fleetech/shared/riderPresentation';
import { formatDate, rupeesWithSymbol } from '@fleetech/shared/format';
import { spacing as s, typeSize } from '@fleetech/shared/design/metrics';
import { Button, Label, styles } from '../../src/components/ui';
import { PageButtons, RentSummary, RiderPage, RiderPanel } from '../../src/rider/components';
import { shareReceipt } from '../../src/rider/receipts';
import { riderWorkspaceKey } from '../../src/rider/workspace';
import { useAppTheme } from '../../src/theme';

function Receipt({ payment }: { payment: RiderWorkspaceData['payments'][number] }) {
  const busy = useRef(false);
  const cache = useQueryClient();
  const { colors } = useAppTheme();
  const download = useMutation({ mutationFn: async (id: string) => {
    try { await shareReceipt(id); } finally { busy.current = false; }
  }, onSuccess: () => { void cache.invalidateQueries({ queryKey: riderWorkspaceKey }); } });
  if (!canDownloadRiderReceipt(payment)) return <Label>{unavailableReceiptLabel(payment)}</Label>;
  return <>
    <Button icon="download-outline" loading={download.isPending} accessibilityLabel={`Save or share receipt ${payment.receipt}`}
      onPress={() => { if (!busy.current) { busy.current = true; download.mutate(payment.paymentId); } }}>{payment.receipt}</Button>
    {download.error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{download.error instanceof ApiError
      ? failureMessage(download.error) : 'Could not save or share this receipt. Select it to try again.'}</Label>}
  </>;
}
export default function Payments() {
  const [page, setPage] = useState(0);
  const { colors } = useAppTheme();
  return <RiderPage title="Payments">{data => {
    const current = Math.min(page, Math.max(0, Math.ceil(data.payments.length / 6) - 1));
    const payments = paginate(data.payments, current, 6);
    return <><RentSummary data={data} /><RiderPanel title="Payment history">
      {payments.content.length ? payments.content.map((payment, index) => <View key={payment.paymentId ?? `${payment.date}-${index}`}
        style={{ gap: s.xs, borderBottomWidth: 1, borderColor: colors.base.divider, paddingBottom: s.md }}>
        <View style={[styles.row, { alignItems: 'flex-start' }]}><View style={{ flex: 1 }}><Receipt payment={payment} />
          <Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{formatDate(payment.date)}</Label></View>
          <Label style={{ color: canDownloadRiderReceipt(payment) ? colors.status.good.fg : colors.base.text }}>{rupeesWithSymbol(payment.amount)}</Label>
        </View>
      </View>) : <Label>No payments recorded.</Label>}
      {payments.totalElements > 0 && <PageButtons page={current} totalPages={payments.totalPages} onPage={setPage} />}
    </RiderPanel></>;
  }}</RiderPage>;
}
