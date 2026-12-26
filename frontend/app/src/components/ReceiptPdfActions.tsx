import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import IconButton from '@mui/material/IconButton';
import Stack from '@mui/material/Stack';
import Tooltip from '@mui/material/Tooltip';
import Typography from '@mui/material/Typography';
import useMediaQuery from '@mui/material/useMediaQuery';
import { useTheme } from '@mui/material/styles';
import FileDownloadOutlined from '@mui/icons-material/FileDownloadOutlined';
import VisibilityOutlined from '@mui/icons-material/VisibilityOutlined';
import { useMutation } from '@tanstack/react-query';
import { useToast } from '../app/toastContext';
import { touchTarget, typeSize } from '../theme/tokens';

const iconButton = { width: touchTarget, height: touchTarget, border: 1, borderColor: 'divider', color: 'primary.main' };

function savePdf(pdf: Blob, receiptNo: string) {
  const url = URL.createObjectURL(pdf);
  const link = document.createElement('a');
  link.href = url;
  link.download = `${receiptNo}.pdf`;
  document.body.append(link);
  link.click();
  link.remove();
  // Let the browser consume the blob after the click handler returns.
  window.setTimeout(() => URL.revokeObjectURL(url), 30_000);
}

function ReceiptPdfPages({ pdf }: { pdf: Blob }) {
  const pages = useRef<HTMLDivElement>(null);
  const [status, setStatus] = useState<'loading' | 'ready' | 'error'>('loading');

  useEffect(() => {
    const target = pages.current!;
    const controller = new AbortController();
    void import('./renderReceiptPdf')
      .then(({ renderReceiptPdf }) => renderReceiptPdf(pdf, target, controller.signal))
      .then(() => { if (!controller.signal.aborted) setStatus('ready'); })
      .catch(() => { if (!controller.signal.aborted) setStatus('error'); });
    return () => controller.abort();
  }, [pdf]);

  return <>
    {status === 'loading' && <Typography role="status">Rendering receipt…</Typography>}
    {status === 'error' && <Typography role="alert" color="error">
      Could not display the receipt. Close the preview and try again, or select Download.
    </Typography>}
    <Box ref={pages} hidden={status !== 'ready'} sx={{ '& canvas': { display: 'block', width: '100%', height: 'auto' } }} />
  </>;
}

type Props = {
  receiptNo?: string;
  riderName?: string;
  loadReceipt: () => Promise<{ pdf: Blob; receiptNo: string }>;
  onDownload?: () => Promise<void>;
  labelReceipt?: boolean;
  leading?: ReactNode;
};

export function ReceiptPdfActions({ receiptNo, riderName, loadReceipt, onDownload, labelReceipt = false, leading }: Props) {
  const theme = useTheme();
  const phone = useMediaQuery(theme.breakpoints.down('sm'));
  const titleId = useId();
  const notify = useToast();
  const [open, setOpen] = useState(false);
  const preview = useMutation({ mutationFn: loadReceipt, gcTime: 0 });
  const download = useMutation({
    mutationFn: async () => {
      const { pdf, receiptNo } = await loadReceipt();
      await onDownload?.();
      savePdf(pdf, receiptNo);
      notify('Receipt download started');
    },
  });
  const close = () => {
    setOpen(false);
    preview.reset();
  };
  const startPreview = () => { setOpen(true); preview.mutate(); };
  const startDownload = () => { if (!download.isPending) download.mutate(); };
  const subject = receiptNo ? `receipt ${receiptNo}` : riderName ? `receipt for ${riderName}` : 'receipt';
  const previewLabel = `Preview ${subject}`;
  const downloadLabel = `Download ${subject} as PDF`;
  const previewNo = preview.data?.receiptNo ?? receiptNo;

  return <Stack spacing={1}>
    <Stack direction="row" spacing={2} sx={{ alignItems: 'center', justifyContent: 'space-between' }}>
      {leading}
      <Stack direction="row" spacing={2} sx={{ flexShrink: 0 }}>
        {phone ? <>
          <Tooltip title="Preview" describeChild>
            <IconButton aria-label={previewLabel} onClick={startPreview} sx={iconButton}>
              <VisibilityOutlined fontSize="small" />
            </IconButton>
          </Tooltip>
          <Tooltip title="Download" describeChild>
            <IconButton aria-label={downloadLabel} aria-busy={download.isPending} onClick={startDownload} sx={iconButton}>
              {download.isPending ? <CircularProgress aria-hidden size={typeSize.h5} /> : <FileDownloadOutlined fontSize="small" />}
            </IconButton>
          </Tooltip>
        </> : <>
          <Button variant="outlined" size="small" aria-label={labelReceipt ? previewLabel : undefined} onClick={startPreview}>
            Preview
          </Button>
          <Button variant="outlined" size="small" aria-label={labelReceipt ? downloadLabel : undefined}
            aria-busy={download.isPending} onClick={startDownload}>
            {download.isPending ? 'Downloading…' : 'Download'}
          </Button>
        </>}
      </Stack>
    </Stack>
    {download.isError && <Typography role="alert" variant="caption" color="error">
      {download.error.message} Select Download to retry.
    </Typography>}
    <Dialog open={open} onClose={close} fullScreen={phone} fullWidth maxWidth="sm" aria-labelledby={titleId}>
      <DialogTitle id={titleId}>Receipt preview{previewNo ? ` · ${previewNo}` : ''}</DialogTitle>
      <DialogContent>
        {preview.isPending && <Typography role="status">Loading receipt…</Typography>}
        {preview.isError && <Typography role="alert" color="error">{preview.error.message}</Typography>}
        {preview.data && <ReceiptPdfPages pdf={preview.data.pdf} />}
      </DialogContent>
      <DialogActions>
        {preview.isError && <Button onClick={() => preview.mutate()}>Retry</Button>}
        <Button onClick={close}>Close</Button>
      </DialogActions>
    </Dialog>
  </Stack>;
}
