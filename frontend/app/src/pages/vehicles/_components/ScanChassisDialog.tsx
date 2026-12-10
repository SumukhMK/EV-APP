import { useEffect, useState, type DragEvent } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Chip from '@mui/material/Chip';
import CircularProgress from '@mui/material/CircularProgress';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import Typography from '@mui/material/Typography';
import { scanChassisFile } from '../../../lib/api/scans';
import { ApiError } from '../../../lib/api/client';
import { CHASSIS_PROBLEM_TEXT } from '../../../lib/idnumbers';
import { shrinkImage } from '../../../lib/image/shrinkImage';
import { ScanBadge } from '../../../components/ScanBadge';
import { accent, layer, neutral } from '../../../theme/tokens';
import type { ScanField, ScanResult } from '../../../types/scan';

/**
 * What the operator chose: the number, and the RC's registration when one was
 * read, each with the confidence and source of that reading for the form's badge.
 */
export interface ChassisChoice {
  scanId: string | null;
  /** Null when only the RC's registration was read. */
  chassisNumber: ScanField | null;
  registrationNumber: ScanField | null;
}

type Phase = { kind: 'pick' } | { kind: 'scanning' } | { kind: 'result'; result: ScanResult };

interface Props {
  open: boolean;
  /** The model on the form, so the server can check the maker prefix. */
  model?: string;
  onClose: () => void;
  /** Called with the chosen reading; the dialog closes itself after. */
  onApply: (choice: ChassisChoice) => void;
}

/**
 * Reads a photo of the chassis plate or the RC and offers up to three
 * readings beside the photo, so the operator compares them with the stamping
 * before one goes into the form. Loaded lazily from AddVehicle.
 */
export default function ScanChassisDialog({ open, model, onClose, onApply }: Props) {
  const [phase, setPhase] = useState<Phase>({ kind: 'pick' });
  const [photoUrl, setPhotoUrl] = useState<string | null>(null);
  const [selected, setSelected] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [dragging, setDragging] = useState(false);

  // The preview URL holds the photo in memory until revoked.
  useEffect(() => () => {
    if (photoUrl) URL.revokeObjectURL(photoUrl);
  }, [photoUrl]);

  const reset = () => {
    setPhase({ kind: 'pick' });
    setPhotoUrl(null);
    setSelected(0);
    setError(null);
  };

  const close = () => {
    reset();
    onClose();
  };

  const pick = async (picked: File | undefined) => {
    if (!picked) return;
    if (!picked.type.startsWith('image/')) {
      setError('Choose a photo of the plate or the RC.');
      return;
    }
    setError(null);
    setPhotoUrl(typeof URL.createObjectURL === 'function' ? URL.createObjectURL(picked) : null);
    setPhase({ kind: 'scanning' });
    try {
      const result = await scanChassisFile(await shrinkImage(picked), model || undefined);
      // The best reading is chosen already; the operator only acts to pick another.
      setSelected(0);
      setPhase({ kind: 'result', result });
    } catch (e) {
      setPhase({ kind: 'pick' });
      setPhotoUrl(null);
      if (e instanceof ApiError && e.status === 503) setError('Busy, try again in a minute');
      else setError(e instanceof Error ? e.message : 'Could not read the photo');
    }
  };

  const onDrop = (e: DragEvent) => {
    e.preventDefault();
    setDragging(false);
    void pick(e.dataTransfer.files[0]);
  };

  const result = phase.kind === 'result' ? phase.result : null;
  const candidates = result?.chassisCandidates.slice(0, 3) ?? [];
  const chosen = candidates[selected] ?? null;
  const registration = result?.fields.registrationNumber ?? null;

  return (
    // Above the page tour (its spotlight and bubble sit at 1300-1301), so a
    // tour step left running never covers the scan the operator opened.
    <Dialog open={open} onClose={close} maxWidth="sm" fullWidth sx={{ zIndex: layer.aboveTour }}>
      <DialogTitle sx={{ fontSize: 16 }}>Scan chassis</DialogTitle>
      <DialogContent>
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
            <Typography sx={{ fontSize: 15 }}>Drop a photo of the chassis plate or the RC</Typography>
            <Typography sx={{ fontSize: 13, color: 'grey.500', mt: 2, mb: 4 }}>
              Fill the frame with the number, straight on and in good light.
            </Typography>
            {/* Two inputs: `capture` sends a phone straight to the camera, so a
                photo already in the gallery needs the second one. */}
            <Box sx={{ display: 'flex', gap: 3, justifyContent: 'center', flexWrap: 'wrap' }}>
              <Button variant="contained" component="label">
                Take photo
                <input
                  hidden
                  type="file"
                  accept="image/*"
                  capture="environment"
                  aria-label="Chassis photo"
                  onChange={(e) => {
                    void pick(e.target.files?.[0]);
                    e.target.value = '';
                  }}
                />
              </Button>
              <Button variant="outlined" component="label">
                Choose file
                <input
                  hidden
                  type="file"
                  accept="image/*"
                  aria-label="Chassis file"
                  onChange={(e) => {
                    void pick(e.target.files?.[0]);
                    e.target.value = '';
                  }}
                />
              </Button>
            </Box>
          </Box>
        )}

        {phase.kind === 'scanning' && (
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 3, py: 5 }}>
            <CircularProgress size={20} />
            <Typography sx={{ fontSize: 14 }}>Reading the photo…</Typography>
          </Box>
        )}

        {result && (
          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: photoUrl ? '1fr 1fr' : '1fr' }, gap: 4 }}>
            {photoUrl && (
              <Box
                component="img"
                src={photoUrl}
                alt="The photo that was read"
                sx={{ width: '100%', maxHeight: 260, objectFit: 'contain', borderRadius: 1, background: neutral[900] }}
              />
            )}
            <Box sx={{ display: 'grid', gap: 3, alignContent: 'start' }}>
              {candidates.length === 0 ? (
                <Typography sx={{ fontSize: 14 }}>
                  {registration
                    ? 'No chassis number could be read, but the registration was. Type the chassis number.'
                    : 'No chassis number could be read from this photo.'}
                </Typography>
              ) : (
                <>
                  <Typography sx={{ fontSize: 13, color: 'grey.500' }}>Pick the one that matches the plate</Typography>
                  <Box role="radiogroup" aria-label="Chassis readings" sx={{ display: 'flex', gap: 2, flexWrap: 'wrap' }}>
                    {candidates.map((c, i) => (
                      <Chip
                        key={c.value}
                        role="radio"
                        aria-checked={i === selected}
                        label={c.value}
                        onClick={() => setSelected(i)}
                        color={i === selected ? 'primary' : 'default'}
                        variant={i === selected ? 'filled' : 'outlined'}
                        sx={{ fontFamily: 'monospace', letterSpacing: 0.5 }}
                      />
                    ))}
                  </Box>
                  {chosen && chosen.problems.length > 0 && (
                    <Typography sx={{ fontSize: 13, color: 'warning.main' }}>
                      {chosen.problems.map((p) => CHASSIS_PROBLEM_TEXT[p]).join('. ')}.
                    </Typography>
                  )}
                </>
              )}
              {registration && (
                <Box sx={{ display: 'flex', gap: 2, alignItems: 'baseline', flexWrap: 'wrap' }}>
                  <Typography sx={{ fontSize: 13, color: 'grey.500' }}>Registration</Typography>
                  <Typography sx={{ fontSize: 14 }}>{registration.value}</Typography>
                  <ScanBadge field={registration} />
                </Box>
              )}
              {result.warnings.map((w) => (
                <Alert key={w.code} severity="warning" variant="outlined">
                  {w.message}
                </Alert>
              ))}
            </Box>
          </Box>
        )}
      </DialogContent>
      <DialogActions>
        <Button color="inherit" onClick={close}>
          Cancel
        </Button>
        {result && (
          <>
            <Button color="inherit" onClick={reset}>
              Scan another
            </Button>
            {(chosen || registration) && (
              <Button
                variant="contained"
                onClick={() => {
                  onApply({
                    scanId: result.scanId,
                    chassisNumber: chosen
                      ? { value: chosen.value, confidence: chosen.confidence, source: result.source }
                      : null,
                    registrationNumber: registration,
                  });
                  close();
                }}
              >
                {chosen ? 'Use this number' : 'Use this registration'}
              </Button>
            )}
          </>
        )}
      </DialogActions>
    </Dialog>
  );
}
