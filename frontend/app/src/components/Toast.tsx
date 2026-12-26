import { useRef, useState } from 'react';
import CloseIcon from '@mui/icons-material/Close';
import Button from '@mui/material/Button';
import IconButton from '@mui/material/IconButton';
import Portal from '@mui/material/Portal';
import Snackbar from '@mui/material/Snackbar';
import type { ToastOptions } from '../app/toastContext';
import { base, mix } from '../theme/tokens';

const controlStyles = {
  color: base.inverseText,
  '&:hover': { backgroundColor: mix(base.inverseText, 10) },
  '&:focus-visible': { outlineColor: base.inverseText },
};

export default function Toast({ notice, onDismiss }: {
  notice: ToastOptions & { message: string };
  onDismiss: () => void;
}) {
  const acting = useRef(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');

  async function runAction() {
    if (acting.current || !notice.action) return;
    acting.current = true;
    setPending(true);
    setError('');
    try {
      await notice.action.run();
      onDismiss();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Could not complete the action. Try again.');
    } finally {
      acting.current = false;
      setPending(false);
    }
  }

  return (
    <Portal>
      <Snackbar
        open
        anchorOrigin={{ vertical: 'top', horizontal: 'center' }}
        autoHideDuration={pending ? null : notice.duration ?? 4500}
        onClose={(_, reason) => { if (!acting.current && reason !== 'clickaway') onDismiss(); }}
        message={error || notice.message}
        slotProps={{ content: {
          role: 'status',
          sx: { backgroundColor: base.inverseSurface, color: base.inverseText },
        } }}
        action={<>
          {notice.action && <Button size="small" color="inherit" disabled={pending}
            sx={{ ...controlStyles, borderColor: base.inverseText, '&:hover': { ...controlStyles['&:hover'], borderColor: base.inverseText } }}
            onClick={() => void runAction()}>
            {notice.action.label}
          </Button>}
          <IconButton size="small" color="inherit" aria-label="Dismiss notification" disabled={pending}
            sx={controlStyles} onClick={onDismiss}>
            <CloseIcon fontSize="small" />
          </IconButton>
        </>}
      />
    </Portal>
  );
}
