import { useState, type FormEvent } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import Alert from '@mui/material/Alert';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import Snackbar from '@mui/material/Snackbar';
import Stack from '@mui/material/Stack';
import TextField from '@mui/material/TextField';
import IconButton from '@mui/material/IconButton';
import InputAdornment from '@mui/material/InputAdornment';
import VisibilityOutlined from '@mui/icons-material/VisibilityOutlined';
import VisibilityOffOutlined from '@mui/icons-material/VisibilityOffOutlined';
import type { RiderDetail } from '../../../types';
import { request } from '../../../lib/api/client';

type Mode = 'create' | 'reset';
const loginPath = (rider: RiderDetail) => '/riders/' + encodeURIComponent(rider.id) + '/login';

/** Admin-only: creates the rider's app login, or resets it once it exists. */
export function RiderLoginAccess({ rider }: { rider: RiderDetail }) {
  return rider.hasLoginAccount ? <RiderLoginDialog rider={rider} mode="reset" /> : <RiderLoginDialog rider={rider} mode="create" />;
}
function RiderLoginDialog({ rider, mode }: { rider: RiderDetail; mode: Mode }) {
  const client = useQueryClient();
  const [open, setOpen] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  const [reveal, setReveal] = useState(false);
  const [done, setDone] = useState(false);
  const reset = mode === 'reset';
  // Read fresh on every opening: another admin may have changed it since.
  const account = useQuery({
    queryKey: ['rider', rider.id, 'login'],
    queryFn: () => request<{ email: string }>(loginPath(rider)),
    enabled: open && reset,
    staleTime: 0,
    gcTime: 0,
  });

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;
    const fields = new FormData(event.currentTarget);
    setPending(true);
    setError('');
    try {
      await request(loginPath(rider), {
        method: reset ? 'PUT' : 'POST', body: { email: fields.get('email'), password: fields.get('password') },
      });
      setOpen(false);
      setDone(true);
      await Promise.all([
        client.invalidateQueries({ queryKey: ['rider', rider.id] }),
        client.invalidateQueries({ queryKey: ['users', 'list'] }),
        client.invalidateQueries({ queryKey: ['audit'] }),
      ]);
    } catch (e) {
      setError(e instanceof Error ? e.message : reset ? 'Could not reset the rider login.' : 'Could not create the rider login.');
    } finally {
      setPending(false);
    }
  }

  const loadingAccount = reset && account.isPending;
  return <>
    <Button size="small" variant="outlined" onClick={() => { setReveal(false); setError(''); setOpen(true); }}>
      {reset ? 'Reset rider login' : 'Set up rider login'}
    </Button>
    <Dialog open={open} onClose={pending ? undefined : () => setOpen(false)} aria-labelledby="rider-login-title" fullWidth maxWidth="xs">
      <form onSubmit={save}>
        <DialogTitle id="rider-login-title">{reset ? `Reset login for ${rider.name}` : `Create login for ${rider.name}`}</DialogTitle>
        <DialogContent><Stack spacing={3} sx={{ pt: 1 }}>
          {reset && <Alert severity="warning">
            Saving signs {rider.name} out of the rider app on every phone. Share the new password with the rider.
          </Alert>}
          {loadingAccount ? <Stack direction="row" spacing={2} role="status" sx={{ alignItems: 'center' }}>
            <CircularProgress size={20} /><span>Loading the current login…</span>
          </Stack> : reset && account.error ? <Alert severity="error" action={
            <Button color="inherit" size="small" onClick={() => void account.refetch()}>Try again</Button>}>
            {account.error instanceof Error ? account.error.message : 'Could not load the current login.'}
          </Alert> : <>
            <TextField key={account.data?.email ?? 'new'} name="email" type="email" label="Rider email" required autoComplete="off"
              defaultValue={account.data?.email ?? ''} slotProps={{ htmlInput: { maxLength: 160 } }}
              helperText={reset ? 'The rider signs in with this email' : undefined} />
            <TextField name="password" type={reveal ? 'text' : 'password'} label={reset ? 'New rider password' : 'Rider password'}
              autoComplete="new-password" required helperText="At least 8 characters" slotProps={{
                htmlInput: { minLength: 8, maxLength: 72 },
                input: { endAdornment: <InputAdornment position="end">
                  <IconButton type="button" size="small" aria-label={reveal ? 'Hide password' : 'Show password'}
                    aria-pressed={reveal} onMouseDown={(event) => event.preventDefault()} onClick={() => setReveal((value) => !value)}>
                    {reveal ? <VisibilityOffOutlined fontSize="small" /> : <VisibilityOutlined fontSize="small" />}
                  </IconButton>
                </InputAdornment> },
              }} />
          </>}
          {error && <Alert severity="error">{error}</Alert>}
        </Stack></DialogContent>
        <DialogActions><Button variant="text" disabled={pending} onClick={() => setOpen(false)}>Cancel</Button>
          {/* Never disabled: a second press while saving is ignored by the pending guard. */}
          {!(loadingAccount || (reset && account.error)) && <Button type="submit" aria-busy={pending}>
            {pending ? 'Saving…' : reset ? 'Reset rider login' : 'Create rider login'}
          </Button>}
        </DialogActions>
      </form>
    </Dialog>
    <Snackbar open={done} autoHideDuration={6000} onClose={(_, reason) => reason !== 'clickaway' && setDone(false)}
      anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}
      message={reset ? `${rider.name}'s login was reset. They have been signed out of the rider app.` : `Rider login created for ${rider.name}.`} />
  </>;
}
