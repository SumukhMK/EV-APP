import { useRiderBack } from '../../src/navigation/androidBack';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import MaterialCommunityIcons from '@expo/vector-icons/MaterialCommunityIcons';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { ApiError, paginate } from '@fleetech/shared/api/client';
import { failureMessage } from '@fleetech/shared/api/failure';
import type { RiderWorkspaceData } from '@fleetech/shared/api/riderWorkspace';
import { canDownloadRiderReceipt, unavailableReceiptLabel } from '@fleetech/shared/riderPresentation';
import { formatDate, rupeesWithSymbol } from '@fleetech/shared/format';
import { spacing as s, typeSize, touchTarget } from '@fleetech/shared/design/metrics';
import { radius } from '@fleetech/shared/design/tokens';
import { Button, FloatingNotification, Label, Panel } from '../../src/components/ui';
import { PageButtons, RentSummary, RiderPage } from '../../src/rider/components';
import { downloadReceipt } from '../../src/rider/receipts';
import { ReceiptPreviewModal } from '../../src/rider/ReceiptPreviewModal';
import { ReceiptOperationError } from '../../src/rider/receiptErrors';
import { riderWorkspaceKey } from '../../src/rider/workspace';
import { useAppTheme } from '../../src/theme';

function Receipt({ payment }: { payment: RiderWorkspaceData['payments'][number] }) {
  const busy = useRef(false);
  const [preview, setPreview] = useState(false);
  const [saved, setSaved] = useState<string | null>(null);
  const cache = useQueryClient();
  const { colors } = useAppTheme();
  const download = useMutation({ mutationFn: async ({ id }: { id: string }) => {
    setSaved(null);
    try { return await downloadReceipt(id, payment.receipt ?? id); } finally { busy.current = false; }
  }, onSuccess: name => {
    if (name) setSaved(`Saved ${name} to your selected folder.`);
    void cache.invalidateQueries({ queryKey: riderWorkspaceKey });
  } });
  if (!canDownloadRiderReceipt(payment)) return <Label>{unavailableReceiptLabel(payment)}</Label>;
  return <>
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: s.md }}>
      <Button style={{ flexGrow: 1, flexBasis: touchTarget * 2 }} icon="eye-outline"
        labelStyle={{ fontFamily: 'InterSemiBold' }} accessibilityLabel={`Preview receipt ${payment.receipt}`}
        onPress={() => setPreview(true)}>Preview</Button>
      <Button style={{ flexGrow: 1, flexBasis: touchTarget * 2 }} icon="download-outline"
        labelStyle={{ fontFamily: 'InterSemiBold' }} loading={download.isPending} accessibilityLabel={`Download receipt ${payment.receipt}`}
        onPress={() => { if (!busy.current) { busy.current = true; download.mutate({ id: payment.paymentId }); } }}>Download</Button>
    </View>
    {preview && <ReceiptPreviewModal paymentId={payment.paymentId} receiptNumber={payment.receipt ?? 'Payment receipt'}
      onClose={() => setPreview(false)} onDownload={() => {
        setPreview(false);
        if (!busy.current) { busy.current = true; download.mutate({ id: payment.paymentId }); }
      }} />}
    {saved && <FloatingNotification message={saved} onDismiss={() => setSaved(null)} />}
    {download.error && <Label accessibilityRole="alert" style={{ color: colors.status.bad.fg }}>{download.error instanceof ApiError
      ? failureMessage(download.error) : download.error instanceof ReceiptOperationError ? download.error.message
        : 'Could not open this receipt. Select Preview or Download to try again.'}</Label>}
  </>;
}
export function PaymentHistoryCard({ payment }: { payment: RiderWorkspaceData['payments'][number] }) {
  const { colors } = useAppTheme();
  const reversed = payment.reversed || payment.kind === 'REVERSAL';
  const paid = payment.kind === 'PAYMENT' && !reversed;
  const tone = paid ? colors.status.good : colors.status.neutral;
  return <Panel style={{ borderRadius: radius.lg, gap: s.lg }}>
    <View style={{ flexDirection: 'row', alignItems: 'flex-start', gap: s.md }}>
      <View style={{ width: touchTarget, height: touchTarget, borderRadius: touchTarget / 2,
        backgroundColor: colors.base.bg, alignItems: 'center', justifyContent: 'center' }}>
        <MaterialCommunityIcons accessible={false} name="receipt-text-outline" size={typeSize.title} color={colors.base.accent} />
      </View>
      <View style={{ flex: 1, minWidth: 0, gap: s.xs }}>
        <Label selectable style={{ fontSize: typeSize.small, fontFamily: 'InterSemiBold' }}>
          {payment.receipt ?? (reversed ? 'Payment reversed' : 'Payment')}
        </Label>
        <Label style={{ fontSize: typeSize.caption, color: colors.neutral[400] }}>{formatDate(payment.date)}</Label>
      </View>
      <View style={{ flexShrink: 1, alignItems: 'flex-end', gap: s.xs }}>
        <Label selectable style={{ fontSize: typeSize.title, fontFamily: 'InterSemiBold', color: paid ? tone.fg : colors.base.text }}>
          {rupeesWithSymbol(payment.amount)}
        </Label>
        {(paid || reversed) && <View style={{ flexDirection: 'row', alignItems: 'center', gap: s.xs,
          paddingHorizontal: s.sm, paddingVertical: s.xs, borderRadius: touchTarget / 2, backgroundColor: tone.bg }}>
          <MaterialCommunityIcons accessible={false} name={paid ? 'check-circle-outline' : 'undo-variant'} size={typeSize.caption} color={tone.fg} />
          <Label style={{ fontSize: typeSize.caption, color: tone.fg }}>{paid ? 'Paid' : 'Reversed'}</Label>
        </View>}
      </View>
    </View>
    <Receipt payment={payment} />
  </Panel>;
}
export default function Payments() {
  const [page, setPage] = useState(0);
  const { colors } = useAppTheme();
  useRiderBack('/(rider)/payments', page > 0 ? () => setPage(page - 1) : undefined);
  return <RiderPage title="Payments">{data => {
    const current = Math.min(page, Math.max(0, Math.ceil(data.payments.length / 6) - 1));
    const payments = paginate(data.payments, current, 6);
    return <><RentSummary data={data} /><View style={{ gap: s.md }}>
      <Label accessibilityRole="header" style={{ fontSize: typeSize.overline, letterSpacing: 1.2, color: colors.neutral[500] }}>PAYMENT HISTORY</Label>
      {payments.content.length ? payments.content.map((payment, index) =>
        <PaymentHistoryCard key={payment.paymentId ?? `${payment.date}-${index}`} payment={payment} />
      ) : <Panel><Label>No payments recorded.</Label></Panel>}
      {payments.totalPages > 1 && <PageButtons page={current} totalPages={payments.totalPages} onPage={setPage} />}
    </View></>;
  }}</RiderPage>;
}
