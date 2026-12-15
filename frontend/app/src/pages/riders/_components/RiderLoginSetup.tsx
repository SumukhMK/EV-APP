import { useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import Alert from '@mui/material/Alert';
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import Stack from '@mui/material/Stack';
import TextField from '@mui/material/TextField';
import type { RiderDetail } from '../../../types';
import { request } from '../../../lib/api/client';

export function RiderLoginSetup({ rider }: { rider: RiderDetail }) {
  const client = useQueryClient();
  const [open, setOpen] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;
    const fields = new FormData(event.currentTarget);
    setPending(true);
    setError('');
    try {
      await request('/riders/' + encodeURIComponent(rider.id) + '/login', {
        method: 'POST', body: { email: fields.get('email'), password: fields.get('password') },
      });
      setOpen(false);
      await Promise.all([
        client.invalidateQueries({ queryKey: ['rider', rider.id] }),
        client.invalidateQueries({ queryKey: ['users', 'list'] }),
      ]);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not create the rider login.');
    } finally {
      setPending(false);
    }
  }
  return <>
    <Button size="small" variant="outlined" onClick={() => { setOpen(true); setError(''); }}>Set up rider login</Button>
    <Dialog open={open} onClose={pending ? undefined : () => setOpen(false)} aria-labelledby="login-setup-title" fullWidth maxWidth="xs">
      <form onSubmit={save}>
        <DialogTitle id="login-setup-title">Create login for {rider.name}</DialogTitle>
        <DialogContent><Stack spacing={3} sx={{ pt: 1 }}>
          <TextField name="email" type="email" label="Rider email" required autoComplete="off" slotProps={{ htmlInput: { maxLength: 160 } }} />
          <TextField name="password" type="password" label="Rider password" autoComplete="new-password" required
            helperText="At least 8 characters" slotProps={{ htmlInput: { minLength: 8, maxLength: 72 } }} />
          {error && <Alert severity="error">{error}</Alert>}
        </Stack></DialogContent>
        <DialogActions><Button variant="text" disabled={pending} onClick={() => setOpen(false)}>Cancel</Button>
          <Button type="submit" disabled={pending}>Create rider login</Button></DialogActions>
      </form>
    </Dialog>
  </>;
}
