import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import GlobalStyles from '@mui/material/GlobalStyles';
import Typography from '@mui/material/Typography';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useToast } from '../../app/toastContext';
import { Mono } from '../../components/Mono';
import { downloadReceiptPdf, getPayment, markReceiptIssued } from '../../lib/api/payments';
import { invalidatePayments } from '../../lib/invalidate';
import { PAYMENT_METHOD_LABEL } from '../../lib/labels';
import { formatDateTime } from '../../lib/format';
import { neutral } from '../../theme/tokens';
import { money } from './money';

/** Saves the receipt PDF the same way the rider app does. */
function saveReceiptBlob(pdf: Blob, receiptNo: string) {
  const url = URL.createObjectURL(pdf);
  const link = document.createElement('a');
  link.href = url;
  link.download = `${receiptNo}.pdf`;
  document.body.append(link);
  link.click();
  link.remove();
  // Allow the browser to consume the blob after the click handler returns.
  window.setTimeout(() => URL.revokeObjectURL(url), 30_000);
}

/** One payment, printable. */
export function ReceiptDialog({ paymentId, onClose }: { paymentId: string | null; onClose: () => void }) {
  const queryClient = useQueryClient();
  const notify = useToast();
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
  const download = useMutation({
    mutationFn: async () => {
      if (!p) throw new Error('The receipt is still loading.');
      const pdf = await downloadReceiptPdf(p.id);
      // Same rule as printing: the first download is the issuance.
      if (!p.reversesId) {
        await markReceiptIssued(p.id);
        invalidatePayments(queryClient);
      }
      saveReceiptBlob(pdf, p.receiptNo ?? p.id);
      notify('Receipt download started');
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
      <DialogTitle sx={{ display: 'flex', justifyContent: 'space-between', gap: 3 }}>
        <span>{p?.reversesId ? 'Reversal' : 'Receipt'}</span>
        <Mono sx={{ fontSize: 13, color: neutral[500] }}>{p?.receiptNo ?? ''}</Mono>
      </DialogTitle>
      <DialogContent>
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
      {(print.isError || download.isError) && (
        <Typography role="alert" sx={{ px: 6, color: 'error.main', fontSize: 13 }}>
          {download.isError
            ? 'Could not download the receipt PDF. Try again.'
            : 'Could not record receipt issuance. Try printing again.'}
        </Typography>
      )}
      <DialogActions className="receipt-actions" sx={{ px: 6, pb: 5 }}>
        <Button color="inherit" onClick={onClose}>Close</Button>
        <Button
          variant="outlined"
          disabled={!p || download.isPending}
          onClick={() => download.mutate()}
        >
          {download.isPending ? 'Downloading…' : 'Download'}
        </Button>
        <Button
          variant="contained"
          disabled={!p || print.isPending}
          onClick={() => print.mutate()}
        >
          Print
        </Button>
      </DialogActions>
    </Dialog>
  );
}

