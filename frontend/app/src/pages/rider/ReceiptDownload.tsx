import DownloadOutlined from '@mui/icons-material/DownloadOutlined';
import Button from '@mui/material/Button';
import Typography from '@mui/material/Typography';
import { useToast } from '../../app/toastContext';
import { useMutation } from '@tanstack/react-query';
import { Mono } from '../../components/Mono';
import { downloadRiderReceipt, type RiderWorkspaceData } from '../../lib/api/riderWorkspace';
import { canDownloadRiderReceipt, unavailableReceiptLabel } from '../../../../../packages/shared/src/riderPresentation';

export function ReceiptDownload({ payment }: { payment: RiderWorkspaceData['payments'][number] }) {
  const notify = useToast();
  const download = useMutation({
    mutationFn: downloadRiderReceipt,
    onSuccess: (pdf) => {
      const url = URL.createObjectURL(pdf);
      const link = document.createElement('a');
      link.href = url;
      link.download = payment.receipt + '.pdf';
      document.body.append(link);
      link.click();
      link.remove();
      // Allow the browser to consume the blob after the click handler returns.
      window.setTimeout(() => URL.revokeObjectURL(url), 30_000);
      notify('Receipt download started');
    },
  });
  if (!canDownloadRiderReceipt(payment)) return <>{unavailableReceiptLabel(payment)}</>;
  const { paymentId, receipt } = payment;
  return <>
    <Button variant="text" size="small" aria-label={'Download receipt ' + receipt + ' as PDF'}
      aria-busy={download.isPending} onClick={() => { if (!download.isPending) download.mutate(paymentId); }}
      sx={{ px: 0, minWidth: 0, maxWidth: '100%', gap: 1, textAlign: 'left' }}>
      <Mono sx={{ minWidth: 0, whiteSpace: 'normal', overflowWrap: 'anywhere' }}>{receipt}</Mono>
      <DownloadOutlined fontSize="small" />
    </Button>
    {download.isError && <Typography role="alert" variant="caption" sx={{ display: 'block', whiteSpace: 'normal' }}>
      {download.error.message} Select the receipt to retry.
    </Typography>}
  </>;
}
