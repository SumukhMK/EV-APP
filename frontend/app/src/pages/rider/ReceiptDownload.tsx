import Stack from '@mui/material/Stack';
import { Mono } from '../../components/Mono';
import { ReceiptPdfActions } from '../../components/ReceiptPdfActions';
import { downloadRiderReceipt, type RiderWorkspaceData } from '../../lib/api/riderWorkspace';
import { typeSize } from '../../theme/tokens';
import { canDownloadRiderReceipt, unavailableReceiptLabel } from '../../../../../packages/shared/src/riderPresentation';

export function ReceiptDownload({ payment, compact = false }: { payment: RiderWorkspaceData['payments'][number]; compact?: boolean }) {
  if (!canDownloadRiderReceipt(payment)) return <>{unavailableReceiptLabel(payment)}</>;
  const { paymentId, receipt } = payment;
  const number = <Mono sx={{ fontSize: compact ? typeSize.caption : undefined, overflowWrap: 'anywhere' }}>{receipt}</Mono>;
  return <Stack spacing={1} sx={{ alignItems: compact ? 'stretch' : 'start' }}>
    {!compact && number}
    <ReceiptPdfActions key={paymentId} receiptNo={receipt} leading={compact ? number : undefined}
      loadReceipt={async () => ({ pdf: await downloadRiderReceipt(paymentId), receiptNo: receipt })} labelReceipt />
  </Stack>;
}
