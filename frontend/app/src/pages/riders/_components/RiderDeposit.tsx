import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Stack from '@mui/material/Stack';
import TextField from '@mui/material/TextField';
import { useBlocker, useBeforeUnload } from 'react-router-dom';
import { DefinitionList } from '../../../components/DefinitionList';
import { ConfirmDialog } from '../../../components/ConfirmDialog';
import { Panel } from '../../../components/Panel';
import { shakeStyles, useShakeValidation } from '../../../hooks/useShakeValidation';
import { ApiError } from '../../../lib/api/client';
import { useToast } from '../../../app/toastContext';
import { recordDepositTopUp } from '../../../lib/api/riders';
import { rupeesWithSymbol } from '../../../lib/format';
import { invalidatePayments, invalidateRiders } from '../../../lib/invalidate';
import { depositTopUpSchema } from '../../../lib/schemas/deposit';
import type { RiderDetail } from '../../../types';

export function RiderDeposit({ rider, canManage }: { rider: RiderDetail; canManage: boolean }) {
  const [editing, setEditing] = useState(false);
  const available = rider.availableDepositBalance;
  const plan = rider.depositPlan;
  const canTopUp = canManage && plan != null && available != null && available < plan;
  return (
    <Panel label="Security deposit" sx={{ mt: 5 }}>
      <DefinitionList columns={2} items={[
        { label: 'Deposit plan', value: plan == null ? '—' : rupeesWithSymbol(plan) },
        {
          label: 'Available deposit balance',
          value: available == null ? 'Not recorded' : rupeesWithSymbol(available),
        },
      ]} />
      {canTopUp && (editing ? (
        <DepositForm riderId={rider.id} close={() => setEditing(false)} />
      ) : (
        <Button sx={{ mt: 2 }} onClick={() => setEditing(true)}>Record top-up</Button>
      ))}
    </Panel>
  );
}

function DepositForm({ riderId, close }: { riderId: string; close: () => void }) {
  const queryClient = useQueryClient();
  const notify = useToast();
  const [reference] = useState(() => crypto.randomUUID());
  const { containerRef, shake } = useShakeValidation();
  const form = useForm({
    resolver: zodResolver(depositTopUpSchema),
    defaultValues: { amount: '' },
  });
  const { isDirty } = form.formState;
  const blocker = useBlocker(isDirty);
  useBeforeUnload((event) => {
    if (!isDirty) return;
    event.preventDefault();
    event.returnValue = '';
  });
  const [discarding, setDiscarding] = useState(false);
  const save = useMutation({
    mutationFn: ({ amount }: { amount: string }) => recordDepositTopUp(riderId, Number(amount) * 100, reference),
    onSuccess: (_, { amount }) => {
      invalidateRiders(queryClient);
      invalidatePayments(queryClient);
      notify(`Deposit top-up recorded · ${rupeesWithSymbol(Number(amount) * 100)}`);
      close();
    },
    onError: (error) => {
      if (error instanceof ApiError && error.field === 'amount') {
        form.setError(error.field, { message: error.message }, { shouldFocus: true });
        setTimeout(shake, 0);
      }
    },
  });
  return (
    <>
      <Box component="form" ref={containerRef} noValidate sx={{ ...shakeStyles, mt: 2 }}
        onSubmit={form.handleSubmit((values) => { if (!save.isPending) save.mutate(values); }, () => setTimeout(shake, 0))}
      >
        <Stack spacing={2}>
          <Controller name="amount" control={form.control} render={({ field: { ref, ...field }, fieldState }) => (
            <TextField {...field} inputRef={ref} label="Top-up received (₹)" required
              error={fieldState.invalid} helperText={fieldState.error?.message} slotProps={{ htmlInput: { inputMode: 'numeric' } }} />
          )} />
          {save.error && (
            <Alert severity="error">{save.error.message}</Alert>
          )}
          <Stack direction="row" spacing={1}>
            <Button type="submit" variant="contained" aria-busy={save.isPending}>{save.isPending ? 'Saving…' : 'Record top-up'}</Button>
            <Button onClick={() => isDirty ? setDiscarding(true) : close()}>Cancel</Button>
          </Stack>
        </Stack>
      </Box>
      <ConfirmDialog open={discarding || blocker.state === 'blocked'} title="Discard deposit changes?"
        message="The amount you entered will be lost." confirmLabel="Discard"
        onCancel={() => { setDiscarding(false); if (blocker.state === 'blocked') blocker.reset(); }}
        onConfirm={() => { if (blocker.state === 'blocked') blocker.proceed(); else close(); }}
      />
    </>
  );
}
