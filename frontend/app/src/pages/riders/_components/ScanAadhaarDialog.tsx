import { useRef, useState, type DragEvent } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Checkbox from '@mui/material/Checkbox';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import FormControlLabel from '@mui/material/FormControlLabel';
import TextField from '@mui/material/TextField';
import IconButton from '@mui/material/IconButton';
import InputAdornment from '@mui/material/InputAdornment';
import VisibilityOutlined from '@mui/icons-material/VisibilityOutlined';
import VisibilityOffOutlined from '@mui/icons-material/VisibilityOffOutlined';
import Typography from '@mui/material/Typography';
import { useQuery } from '@tanstack/react-query';
import { getScanCapabilities, scanAadhaarFile } from '../../../lib/api/scans';
import { ApiError } from '../../../lib/api/client';
import { shrinkImage } from '../../../lib/image/shrinkImage';
import { GENDER_LABEL } from '../../../lib/labels';
import { shakeStyles } from '../../../hooks/useShakeValidation';
import { ScanBadge } from '../../../components/ScanBadge';
import { accent, layer, neutral } from '../../../theme/tokens';
import {
  PDF_PASSWORD_REQUIRED,
  PDF_PASSWORD_WRONG,
  type ScanFieldKey,
  type ScanResult,
} from '../../../types/scan';

const ACCEPT = 'image/jpeg,image/png,application/pdf';

const FIELD_LABEL: Partial<Record<ScanFieldKey, string>> = {
  name: 'Name',
  dateOfBirth: 'Date of birth',
  gender: 'Gender',
  permanentAddress: 'Address',
  aadhaarNumber: 'Aadhaar number',
  aadhaarLast4: 'Aadhaar (last 4)',
};

type Phase =
  | { kind: 'pick' }
  | { kind: 'scanning' }
  | { kind: 'password'; message: string; wrong: boolean }
  /** `copyRequested`: keepCopy went with this scan. */
  | { kind: 'result'; result: ScanResult; copyRequested: boolean };

interface Props {
  open: boolean;
  onClose: () => void;
  /** Called with the scan when the operator accepts it; the dialog closes itself after. */
  /** `copyKept`: the server stored a masked copy with this scan. */
  onApply: (result: ScanResult, opts: { copyKept: boolean }) => void;
}

/**
 * Reads an e-Aadhaar PDF or a photo of the card's QR and shows what it found
 * before anything touches the form. Loaded lazily from RiderIdentityStep, so
 * none of this is in the onboarding screen until someone asks to scan.
 */
export default function ScanAadhaarDialog({ open, onClose, onApply }: Props) {
  const [phase, setPhase] = useState<Phase>({ kind: 'pick' });
  const [file, setFile] = useState<File | null>(null);
  const [password, setPassword] = useState('');
  const [revealPassword, setRevealPassword] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [dragging, setDragging] = useState(false);
  const [keepCopy, setKeepCopy] = useState(false);
  const passwordRef = useRef<HTMLInputElement>(null);
  // The option is offered only where the server can store copies.
  const capabilities = useQuery({ queryKey: ['scans', 'capabilities'], queryFn: getScanCapabilities, staleTime: Infinity });
  const canKeepCopy = capabilities.data?.storage === true;

  const reset = () => {
    setPhase({ kind: 'pick' });
    setFile(null);
    setPassword('');
    setRevealPassword(false);
    setError(null);
  };

  const close = () => {
    reset();
    onClose();
  };

  const scan = async (picked: File, pdfPassword?: string) => {
    setError(null);
    setPhase({ kind: 'scanning' });
    try {
      const upload = await shrinkImage(picked);
      const copyRequested = canKeepCopy && keepCopy;
      const result = await scanAadhaarFile(upload, pdfPassword, copyRequested ? true : undefined);
      setPhase({ kind: 'result', result, copyRequested });
    } catch (e) {
      const code = e instanceof ApiError ? e.details?.code : undefined;
      if (e instanceof ApiError && (code === PDF_PASSWORD_REQUIRED || code === PDF_PASSWORD_WRONG)) {
        setPassword('');
        setRevealPassword(false);
        setPhase({ kind: 'password', message: e.message, wrong: code === PDF_PASSWORD_WRONG });
        setTimeout(() => passwordRef.current?.focus(), 0);
        return;
      }
      setPhase({ kind: 'pick' });
      if (e instanceof ApiError && e.status === 503) setError('Busy, try again in a minute');
      else setError(e instanceof Error ? e.message : 'Could not read the card');
    }
  };

  const pick = (picked: File | undefined) => {
    if (!picked) return;
    setFile(picked);
    void scan(picked);
  };

  const submitPassword = () => {
    if (!password.trim() || !file) {
      const input = passwordRef.current;
      const el = input?.closest('.MuiFormControl-root');
      el?.classList.add('shake-field');
      setTimeout(() => el?.classList.remove('shake-field'), 600);
      input?.focus();
      return;
    }
    void scan(file, password);
  };

  const onDrop = (e: DragEvent) => {
    e.preventDefault();
    setDragging(false);
    pick(e.dataTransfer.files[0]);
  };

  return (
    // Above the page tour (its spotlight and bubble sit at 1300-1301), so a
    // tour step left running never covers the scan the operator opened.
    <Dialog open={open} onClose={close} maxWidth="sm" fullWidth sx={{ zIndex: layer.aboveTour }}>
      <DialogTitle sx={{ fontSize: 16 }}>Scan Aadhaar</DialogTitle>
      <DialogContent sx={shakeStyles}>
        {error && (
          <Alert severity="error" variant="outlined" sx={{ mb: 4 }}>
            {error}
          </Alert>
        )}

        {phase.kind === 'pick' && (
          <Box
            onDragOver={(e) => {
              e.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={onDrop}
            sx={{
              border: `1px dashed ${dragging ? accent[400] : neutral[700]}`,
              background: dragging ? accent[900] : undefined,
              borderRadius: 2,
              p: { xs: 5, sm: 7 },
              textAlign: 'center',
            }}
          >
            <Typography sx={{ fontSize: 15 }}>Drop the e-Aadhaar PDF or a photo of the card</Typography>
            <Typography sx={{ fontSize: 13, color: 'grey.500', mt: 2, mb: 4 }}>
              The QR on the card is read first; a photo works if the QR is sharp.
            </Typography>
            {/* Two inputs, because `capture` sends a phone straight to the
                camera — with it on the only input, a downloaded e-Aadhaar PDF
                could not be picked at all. */}
            <Box sx={{ display: 'flex', gap: 3, justifyContent: 'center', flexWrap: 'wrap' }}>
              <Button variant="contained" component="label">
                Take photo
                <input
                  hidden
                  type="file"
                  accept="image/*"
                  capture="environment"
                  aria-label="Aadhaar photo"
                  onChange={(e) => {
                    pick(e.target.files?.[0]);
                    e.target.value = '';
                  }}
                />
              </Button>
              <Button variant="outlined" component="label">
                Choose file
                <input
                  hidden
                  type="file"
                  accept={ACCEPT}
                  aria-label="Aadhaar file"
                  onChange={(e) => {
                    pick(e.target.files?.[0]);
                    e.target.value = '';
                  }}
                />
              </Button>
            </Box>
            {canKeepCopy && (
              <FormControlLabel
                sx={{ mt: 3 }}
                control={<Checkbox checked={keepCopy} onChange={(e) => setKeepCopy(e.target.checked)} />}
                label="Keep a copy (number hidden)"
              />
            )}
          </Box>
        )}

        {phase.kind === 'scanning' && (
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 3, py: 5 }}>
            <CircularProgress size={20} />
            <Typography sx={{ fontSize: 14 }}>Reading the card…</Typography>
          </Box>
        )}

        {phase.kind === 'password' && (
          <Box
            component="form"
            noValidate
            onSubmit={(e) => {
              e.preventDefault();
              submitPassword();
            }}
            sx={{ display: 'grid', gap: 3, pt: 2 }}
          >
            <TextField
              label="PDF password"
              type={revealPassword ? 'text' : 'password'}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              inputRef={passwordRef}
              error={phase.wrong}
              helperText={phase.message}
              autoComplete="off"
              slotProps={{ input: { endAdornment: <InputAdornment position="end">
                <IconButton type="button" size="small" aria-label={revealPassword ? 'Hide password' : 'Show password'}
                  aria-pressed={revealPassword} onMouseDown={(event) => event.preventDefault()}
                  onClick={() => setRevealPassword((value) => !value)}>
                  {revealPassword ? <VisibilityOffOutlined fontSize="small" /> : <VisibilityOutlined fontSize="small" />}
                </IconButton>
              </InputAdornment> } }}
            />
          </Box>
        )}

        {phase.kind === 'result' && <ScanSummary result={phase.result} />}
      </DialogContent>
      <DialogActions>
        <Button color="inherit" onClick={close}>
          Cancel
        </Button>
        {phase.kind === 'password' && <Button onClick={submitPassword}>Open PDF</Button>}
        {phase.kind === 'result' && (
          <>
            <Button color="inherit" onClick={reset}>
              Scan another
            </Button>
            <Button
              variant="contained"
              onClick={() => {
                const notKept = phase.result.warnings.some((w) => w.code === 'COPY_NOT_KEPT');
                onApply(phase.result, { copyKept: phase.copyRequested && !notKept });
                close();
              }}
            >
              Use these details
            </Button>
          </>
        )}
      </DialogActions>
    </Dialog>
  );
}

/** A value as the form will show it: a gender code reads as its label. */
function shown(key: ScanFieldKey, value: string): string {
  return key === 'gender' ? (GENDER_LABEL as Record<string, string>)[value] ?? value : value;
}

function ScanSummary({ result }: { result: ScanResult }) {
  const rows = (Object.keys(FIELD_LABEL) as ScanFieldKey[]).filter((k) => result.fields[k]);
  return (
    <Box sx={{ display: 'grid', gap: 4 }}>
      {rows.length === 0 && <Typography sx={{ fontSize: 14 }}>Nothing could be read from this file.</Typography>}
      <Box component="dl" sx={{ display: 'grid', gridTemplateColumns: 'max-content 1fr', gap: 2, columnGap: 4, m: 0 }}>
        {rows.map((key) => {
          const field = result.fields[key]!;
          return (
            <Box key={key} sx={{ display: 'contents' }}>
              <Typography component="dt" sx={{ fontSize: 13, color: 'grey.500' }}>
                {FIELD_LABEL[key]}
              </Typography>
              <Box component="dd" sx={{ m: 0, display: 'flex', gap: 2, alignItems: 'baseline', flexWrap: 'wrap' }}>
                <Typography component="span" sx={{ fontSize: 14 }}>
                  {shown(key, field.value)}
                </Typography>
                <ScanBadge field={field} />
              </Box>
            </Box>
          );
        })}
      </Box>
      {result.warnings.map((w) => (
        <Alert key={w.code} severity="warning" variant="outlined">
          {w.message}
        </Alert>
      ))}
    </Box>
  );
}
