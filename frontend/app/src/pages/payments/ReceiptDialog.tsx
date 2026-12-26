import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import GlobalStyles from '@mui/material/GlobalStyles';
import Typography from '@mui/material/Typography';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Mono } from '../../components/Mono';
import { ReceiptPdfActions } from '../../components/ReceiptPdfActions';
import { downloadReceiptPdf, getPayment, markReceiptIssued } from '../../lib/api/payments';
import { invalidatePayments } from '../../lib/invalidate';
import { PAYMENT_METHOD_LABEL } from '../../lib/labels';
import { formatDateTime } from '../../lib/format';
import { neutral, touchTarget, typeSize } from '../../theme/tokens';
import { money } from './money';

export function StaffReceiptPdfActions({ paymentId, receiptNo, riderName, reversed = false, onDetails }: {
  paymentId: string;
  receiptNo?: string;
  riderName?: string;
  reversed?: boolean;
  onDetails?: () => void;
}) {
  const queryClient = useQueryClient();
  const subject = receiptNo ? ` ${receiptNo}` : riderName ? ` for ${riderName}` : '';
  const details = onDetails && (
    <Button color="inherit" variant="text" aria-label={`Receipt details${subject}`} onClick={onDetails}
      sx={{ minHeight: touchTarget, px: 0, textAlign: 'left' }}>
      {receiptNo ? <Mono sx={{ fontSize: typeSize.caption, overflowWrap: 'anywhere' }}>{receiptNo}</Mono> : 'Receipt details'}
    </Button>
  );
  if (reversed) return details;
  return <ReceiptPdfActions
    key={paymentId}
    receiptNo={receiptNo}
    riderName={riderName}
    leading={details}
    loadReceipt={async () => {
      // Collections only has the latest payment ID. Resolve its receipt on demand.
      const number = receiptNo ?? (await getPayment(paymentId)).receiptNo;
      if (!number) throw new Error('Receipt unavailable');
      return { pdf: await downloadReceiptPdf(paymentId), receiptNo: number };
    }}
    onDownload={async () => {
      await markReceiptIssued(paymentId);
      invalidatePayments(queryClient);
    }}
  />;
}

/** One payment, printable. */
export function ReceiptDialog({ paymentId, onClose }: { paymentId: string | null; onClose: () => void }) {
  const queryClient = useQueryClient();
  const payment = useQuery({
    queryKey: ['payments', 'payment', paymentId],
    queryFn: () => getPayment(paymentId!),
    enabled: Boolean(paymentId),
  });
  const p = payment.data;
  const print = useMutation({
    mutationFn: async () => {
      if (!p) return;
      // Persist issuance before printing so reversal permissions stay accurate.
      if (!p.reversesId) {
        await markReceiptIssued(p.id);
        invalidatePayments(queryClient);
      }
      window.print();
    },
  });
  const row = (label: string, value: string, strong = false) => (
    <Box sx={{ display: 'flex', justifyContent: 'space-between', gap: 3, py: 0.75, fontWeight: strong ? 600 : 400 }}>
      <span>{label}</span>
      <Mono sx={{ fontSize: 14, fontWeight: 'inherit' }}>{value}</Mono>
    </Box>
  );
  return (
    <Dialog open={Boolean(paymentId)} onClose={onClose} maxWidth="xs" fullWidth className="receipt-dialog">
      <GlobalStyles styles={{ '@media print': { 'body > *:not(.receipt-dialog)': { display: 'none !important' }, '.receipt-actions': { display: 'none !important' } } }} />
      <DialogTitle sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline', flexWrap: 'wrap',
        columnGap: 3, rowGap: 1, px: { xs: 4, sm: 6 } }}>
        <span>{p?.reversesId ? 'Reversal' : 'Receipt'}</span>
        <Mono sx={{ fontSize: typeSize.h6, color: neutral[500], overflowWrap: 'anywhere' }}>{p?.receiptNo ?? ''}</Mono>
      </DialogTitle>
      <DialogContent sx={{ px: { xs: 4, sm: 6 } }}>
        {!p ? (
          <Typography sx={{ fontSize: 14 }}>{payment.isError ? 'Could not load this payment.' : 'Loading…'}</Typography>
        ) : (
          <Box sx={{ fontSize: 14 }}>
            <Typography sx={{ fontSize: 17, fontWeight: 600 }}>
              {p.riderName} · {p.riderId}
            </Typography>
            <Mono sx={{ fontSize: 13, color: neutral[500] }}>
              {p.vehicleId ? `${p.vehicleId} · ` : ''}
              {formatDateTime(p.at)}
            </Mono>
            <Box sx={{ borderTop: `1px dashed ${neutral[700]}`, mt: 2.5, pt: 2 }}>
              {p.owedBefore != null && row('Owed before', money(p.owedBefore))}
              {row(
                p.reversesId ? `Reversed · ${PAYMENT_METHOD_LABEL[p.method]}` : `Paid · ${PAYMENT_METHOD_LABEL[p.method]}`,
                money(Math.abs(p.amount)),
                true,
              )}
              {p.owedAfter != null && row(p.owedAfter < 0 ? 'Credit now' : 'Owes now', money(Math.abs(p.owedAfter)))}
            </Box>
            <Box sx={{ borderTop: `1px dashed ${neutral[700]}`, mt: 2, pt: 2, color: neutral[400], fontSize: 13 }}>
              {p.by ? `Taken by ${p.by}` : ''}
              {p.reference ? ` · Reference ${p.reference}` : ''}
              {p.reason ? ` · ${p.reason}` : ''}
              {p.reversed ? ' · This payment was later reversed' : ''}
            </Box>
          </Box>
        )}
      </DialogContent>
      {print.isError && (
        <Typography role="alert" sx={{ px: 6, color: 'error.main', fontSize: 13 }}>
          Could not record receipt issuance. Try printing again.
        </Typography>
      )}
      {p && (!p.receiptNo || p.reversed || p.reversesId) && (
        <Typography variant="body2" color="text.secondary" sx={{ px: 6 }}>Receipt PDF unavailable.</Typography>
      )}
      <DialogActions disableSpacing className="receipt-actions" sx={{ px: { xs: 4, sm: 6 }, pb: 5, gap: 2, flexWrap: 'wrap' }}>
        <Button color="inherit" onClick={onClose} sx={{ minHeight: { xs: touchTarget, sm: 'auto' } }}>Close</Button>
        {p?.receiptNo && !p.reversed && !p.reversesId && <StaffReceiptPdfActions paymentId={p.id} receiptNo={p.receiptNo} />}
        <Button
          variant="contained"
          disabled={!p || print.isPending}
          onClick={() => print.mutate()}
          sx={{ minHeight: { xs: touchTarget, sm: 'auto' } }}
        >
          Print
        </Button>
      </DialogActions>
    </Dialog>
  );
}

