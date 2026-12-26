import { useEffect, useRef, useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { Controller, FormProvider, useForm, useWatch } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { useReturnTo } from '../../app/useReturnTo';
import { shakeStyles, useShakeValidation } from '../../hooks/useShakeValidation';
import { getVehicle } from '../../lib/api/vehicles';
import { PageHeader } from '../../components/PageHeader';
import { Panel } from '../../components/Panel';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { Mono } from '../../components/Mono';
import { DefinitionList } from '../../components/DefinitionList';
import { EmptyState } from '../../components/EmptyState';
import { InfoTip } from '../../components/InfoTip';
import { DerivedField } from '../../components/DerivedField';
import { SelectField } from '../../components/form/SelectField';
import { RiderSearchSelect } from './_components/RiderSearchSelect';
import { SelectionSummary } from './_components/SelectionSummary';
import { DispositionFields } from './_components/DispositionFields';
import { DamageItemsField } from './_components/DamageItemsField';
import { deboardRider } from '../../lib/api/assignments';
import { listAssignedRiders } from '../../lib/api/riders';
import { getRiderAccount } from '../../lib/api/payments';
import { ApiError } from '../../lib/api/client';
import { invalidateAssignments, invalidateServiceJobs } from '../../lib/invalidate';
import {
  deboardRiderSchema,
  today,
  type DeboardRiderValues,
} from '../../lib/schemas/assignment';
import {
  DEBOARD_REASON_LABEL,
  RETURN_CONDITION_LABEL,
  VEHICLE_STATE_LABEL,
} from '../../lib/labels';
import { rupeesWithSymbol } from '../../lib/format';
import { layout } from '../../theme/tokens';
import type { DeboardReason } from '../../types';
import { MandatoryLabel } from '../../components/form/MandatoryLabel';
import { digitsOnly } from '../../lib/inputFormat';

const REASONS = (Object.keys(DEBOARD_REASON_LABEL) as DeboardReason[]).map((r) => ({
  value: r,
  label: DEBOARD_REASON_LABEL[r],
}));

const CONDITIONS = (['NONE', 'MINOR', 'MAJOR', 'ACCIDENT'] as const).map((c) => ({
  value: c,
  label: RETURN_CONDITION_LABEL[c],
}));

/**
 * Screen 12. The gate — nothing else closes an assignment.
 *
 * The rider comes off the active register, because a rider with no bike and no
 * plan running is not active. Re-onboarding is what puts them back.
 *
 * The deposit arithmetic is deliberately not automated: what is deducted for
 * damage is a judgement someone at the desk makes, and the rule was never
 * written down. The screen shows the deposit, the outstanding rent and the
 * refund side by side and lets them settle it, rather than inventing a formula.
 */
const IN_WORKSHOP = new Set(['UNDER_REPAIR', 'QC_PENDING', 'ACCIDENT']);

export function DeboardRider() {
  const navigate = useNavigate();
  const { returnTo, cameFromElsewhere, backLabel } = useReturnTo('/riders');
  const queryClient = useQueryClient();
  const [params] = useSearchParams();
  const [banner, setBanner] = useState<string | null>(null);
  const { containerRef, shake } = useShakeValidation();
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [pendingValues, setPendingValues] = useState<DeboardRiderValues | null>(null);

  const riders = useQuery({
    queryKey: ['riders', 'assigned'],
    queryFn: listAssignedRiders,
  });

  const form = useForm<DeboardRiderValues>({
    resolver: zodResolver(deboardRiderSchema),
    defaultValues: {
      riderId: params.get('riderId') ?? '',
      vehicleId: '',
      returnedOn: today(),
      reason: 'OTHER',
      returnCondition: 'NONE',
      nextVehicleState: 'QC_PENDING',
      outstandingRentRupees: 0,
      depositRefundRupees: 0,
      note: '',
      damageItems: [],
    },
    mode: 'onBlur',
  });

  const picked = useWatch({ control: form.control });
  const rider = riders.data?.find((r) => r.id === picked.riderId);

  // The bike is whichever one the rider holds, carried in the form so the
  // request states what the UI believed and a stale one can be rejected.
  useEffect(() => {
    const held = rider?.currentVehicleId ?? '';
    if (picked.vehicleId !== held) {
      form.setValue('vehicleId', held, { shouldValidate: Boolean(held) });
    }
  }, [rider, picked.vehicleId, form]);

  // The bike the rider holds, for one question: is it already in the workshop?
  const bike = useQuery({
    queryKey: ['vehicle', rider?.currentVehicleId],
    queryFn: () => getVehicle(rider!.currentVehicleId!),
    enabled: Boolean(rider?.currentVehicleId),
  });

  // Everything the rider owes — old weeks and repairs included, the same
  // Owes every money screen shows — typed again in the settlement, because
  // the settlement is what the desk agrees. It used to read only the latest
  // week, so older unpaid weeks were left off the settlement.
  const payments = useQuery({
    queryKey: ['payments', 'account', rider?.id],
    queryFn: () => getRiderAccount(rider!.id),
    enabled: Boolean(rider),
  });
  const outstanding = Math.max(0, payments.data?.owes ?? 0);

  // Start the settlement at what the record says is owed, once per rider, so a
  // refetch never overwrites what the desk typed. A figure typed before the
  // record loaded is kept; one typed for the previously picked rider is not.
  const defaultedFor = useRef<string | null>(null);
  useEffect(() => {
    if (!rider || !payments.data || defaultedFor.current === rider.id) return;
    const switched = defaultedFor.current !== null;
    defaultedFor.current = rider.id;
    if (!switched && form.getFieldState('outstandingRentRupees').isDirty) return;
    form.resetField('outstandingRentRupees', { defaultValue: Math.round(Math.max(0, outstanding) / 100) });
  }, [rider, payments.data, outstanding, form]);

  const save = useMutation({
    mutationFn: (values: DeboardRiderValues) =>
      deboardRider({
        riderId: values.riderId,
        vehicleId: values.vehicleId,
        returnedOn: values.returnedOn,
        reason: values.reason,
        returnCondition: values.returnCondition,
        nextVehicleState: values.nextVehicleState,
        // Rupees at the desk, paise on the wire. Converted once, here.
        outstandingRent: values.outstandingRentRupees * 100,
        // Worked out here, not typed: deposit held minus the rent owed. Anything
        // the damage costs is taken off later, on the service job, once the bike
        // has actually been looked at.
        depositRefund: Math.max(0, (rider?.depositHeld ?? 0) - values.outstandingRentRupees * 100),
        note: values.note,
        damageItems: values.damageItems,
      }),
    onSuccess: (updated) => {
      invalidateAssignments(queryClient);
      invalidateServiceJobs(queryClient);
      navigate(cameFromElsewhere ? returnTo : `/riders/${updated.id}`, {
        state: { notice: `${updated.name} deboarded — the bike is back with the workshop` },
      });
    },
    onError: (error) => {
      if (error instanceof ApiError && error.field === 'depositRefund') {
        setBanner(error.message);
      } else if (error instanceof ApiError && error.field) {
        form.setError(error.field as keyof DeboardRiderValues, { message: error.message });
      } else {
        setBanner(error instanceof Error ? error.message : 'Could not deboard the rider');
      }
    },
  });

  const submit = form.handleSubmit((values) => {
    setBanner(null);
    setPendingValues(values);
    setConfirmOpen(true);
    // On a refusal the error props land after this returns, so shake on the next tick.
  }, () => setTimeout(shake, 0));

  if (riders.isLoading) {
    return (
      <Box sx={{ display: 'grid', placeItems: 'center', minHeight: 320 }}>
        <CircularProgress size={22} />
      </Box>
    );
  }

  if ((riders.data ?? []).length === 0) {
    return (
      <>
        <PageHeader section="Riders" title="Deboard rider" />
        <EmptyState
          title="No rider is holding a bike"
          description="This screen takes a bike back from a rider, and nobody has one right now."
          action={
            <Button component={Link} to="/riders">
              Back to the register
            </Button>
          }
        />
      </>
    );
  }

  // What the deposit covers after the outstanding rent. Shown unclamped: a
  // negative figure means the rider owes more than the deposit covers, and
  // hiding that would be hiding the argument the desk needs to have.
  const net = (rider?.depositHeld ?? 0) - (picked.outstandingRentRupees ?? 0) * 100;
  const refundPaise = Math.max(0, net);
  const netLabel = net >= 0 ? rupeesWithSymbol(net) : `−${rupeesWithSymbol(-net)}`;

  return (
    <FormProvider {...form}>
      <Box component="form" ref={containerRef} onSubmit={submit} noValidate sx={shakeStyles}>
        <PageHeader
          section="Riders"
          title="Deboard rider"
          backTo={cameFromElsewhere ? returnTo : undefined}
          backLabel={backLabel}
          actions={
            <>
              <Button color="inherit" component={Link} to={returnTo}>
                Cancel
              </Button>
              <Button type="submit" disabled={save.isPending}>
                {save.isPending ? 'Saving…' : 'Finish and take the bike back'}
              </Button>
            </>
          }
        />

        {banner && (
          <Alert severity="error" variant="outlined" sx={{ mt: 5 }}>
            {banner}
          </Alert>
        )}

        {/* The work on the left, a live review of it on the right.
            Everything typed into the settlement moves a figure in the review,
            and the review stays in view while it is typed — the settlement is
            the argument this screen exists to settle, so it should not be
            somewhere the operator has to scroll to find. The reading column
            keeps its width; the rail takes the space that used to sit empty. */}
        <Box
          sx={{
            display: 'grid',
            gap: 5,
            mt: 5,
            alignItems: 'start',
            gridTemplateColumns: { xs: '1fr', lg: 'minmax(0, 1fr) 360px' },
            maxWidth: layout.readingMax + 380,
          }}
        >
          <Box sx={{ display: 'grid', gap: 5, minWidth: 0 }}>
          <Panel label="Rider and bike">
            <RiderSearchSelect
              label={<>Rider <MandatoryLabel /></>}
              placeholder="Search by name, rider id, phone or bike id"
              value={picked.riderId ?? ''}
              onChange={(id) => form.setValue('riderId', id, { shouldValidate: true })}
              riders={riders.data ?? []}
              loading={riders.isLoading}
              error={form.formState.errors.riderId?.message}
            />
            <Box sx={{ mt: 5 }}>
              <SelectionSummary
                rider={rider}
                variant="deboard"
                outstandingRent={payments.isLoading ? undefined : outstanding}
              />
            </Box>
            {form.formState.errors.vehicleId && (
              <Typography sx={{ fontSize: 13, color: 'error.main', mt: 3 }}>
                {form.formState.errors.vehicleId.message}
              </Typography>
            )}
            {bike.data && IN_WORKSHOP.has(bike.data.state) && (
              <Alert severity="info" sx={{ mt: 4 }}>
                {bike.data.id} is already in the workshop. The return is written on its open job and the bike stays
                where it is — the destination below does not move it.
              </Alert>
            )}
          </Panel>

          <Panel
            label={<>Why is the bike coming back? <InfoTip title="The condition you pick suggests where the bike should go. You can choose something else, just say why." /></>}
            locked={!rider && 'Pick the rider first'}
          >
            {/* The note sits beside the control it qualifies rather than under
                it — a lone select in a two-column row left half the panel bare. */}
            <Box
              sx={{
                display: 'grid',
                gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' },
                gap: 5,
                alignItems: 'start',
              }}
            >
              <SelectField
                control={form.control}
                name="returnCondition"
                label={<>What condition is the bike in? <MandatoryLabel /></>}
                options={CONDITIONS}
              />
            </Box>
            <Box sx={{ mt: 5 }}>
              <DispositionFields
                control={form.control}
                reasonName="reason"
                reasonLabel="Why is the rider giving it back?"
                reasonOptions={REASONS}
                dateName="returnedOn"
                dateLabel="Date it came back"
                nextStateName="nextVehicleState"
                condition={picked.returnCondition}
              />
            </Box>
            {picked.returnCondition && (picked.returnCondition !== 'NONE' || Boolean(picked.damageItems?.length)) && (
              <Box sx={{ mt: 5 }}>
                <DamageItemsField noDamage={picked.returnCondition === 'NONE'} />
              </Box>
            )}
            <TextField
              label="Notes"
              multiline
              minRows={3}
              fullWidth
              placeholder="Any damage, missing parts, or a disagreement. Also say why if you changed where the bike goes."
              sx={{ mt: 5 }}
              {...form.register('note')}
              error={Boolean(form.formState.errors.note)}
              helperText={form.formState.errors.note?.message}
            />
          </Panel>

          <Panel
            label={<>Money <InfoTip title="Only the rent is settled here — damage is not priced yet. Do not guess a damage deduction: the bike has to be checked first. Whatever the repair costs is decided on the service job, and if it is set to come out of the deposit, it is taken off then. The rider is refunded after that." /></>}
            locked={!rider && 'Pick the rider first'}
          >
            {/* Whole rupees, digits only: a number input also takes "e", "-" and ".". */}
            <Controller
              control={form.control}
              name="outstandingRentRupees"
              render={({ field, fieldState }) => (
                <TextField
                  label={<>Still owed, rent and repairs (₹) <MandatoryLabel /></>}
                  fullWidth
                  value={Number.isFinite(field.value) ? String(field.value) : ''}
                  onChange={(e) => {
                    const digits = digitsOnly(e.target.value, 7);
                    field.onChange(digits === '' ? Number.NaN : Number(digits));
                  }}
                  onBlur={field.onBlur}
                  inputRef={field.ref}
                  error={Boolean(fieldState.error)}
                  helperText={fieldState.error?.message ?? `Our records show ${rupeesWithSymbol(Math.max(0, outstanding))} owed this week. Type what the desk agreed.`}
                  slotProps={{ htmlInput: { inputMode: 'numeric' } }}
                />
              )}
            />
            <Box sx={{ mt: 5 }}>
              <DerivedField
                label="Deposit left after rent owed"
                value={netLabel}
                info="Deposit held − rent still owed. Negative means the rent owed is more than the deposit covers."
              />
            </Box>
          </Panel>
          </Box>

          {/* Sticky so it follows the form down. On a narrow screen it simply
              lands last, which is the order the operator reads anyway: fill
              the form, then check what it is about to do. */}
          <Box sx={{ position: { lg: 'sticky' }, top: 16, minWidth: 0 }}>
            <Panel
              label={<>Before you finish <InfoTip title="Here is what will happen when you confirm: the bike movement and the service job are saved together, and the job shows up in Job cards straight away. The rider stays on the register as Inactive and the bike is freed up — give them another bike from Assign vehicle whenever they are ready." /></>}
              locked={!rider && 'Pick the rider first'}
            >
              <DefinitionList
                divider="top"
                columns={1}
                items={[
                  { label: 'Rider', value: rider ? `${rider.name} · ${rider.id}` : 'Not selected' },
                  {
                    label: 'Condition',
                    value: RETURN_CONDITION_LABEL[picked.returnCondition ?? 'NONE'],
                  },
                  {
                    label: 'Returned bike goes to',
                    value: picked.nextVehicleState
                      ? VEHICLE_STATE_LABEL[picked.nextVehicleState]
                      : '—',
                  },
                  {
                    label: 'Outstanding rent',
                    value: (
                      <Mono sx={{ fontSize: 13 }}>
                        {rupeesWithSymbol((picked.outstandingRentRupees ?? 0) * 100)}
                      </Mono>
                    ),
                  },
                  {
                    label: 'Deposit left, before repairs',
                    value: (
                      <Mono sx={{ fontSize: 13 }}>
                        {rupeesWithSymbol(refundPaise)}
                      </Mono>
                    ),
                  },
                  { label: 'Rider becomes', value: 'Inactive' },
                ]}
              />
            </Panel>
          </Box>
        </Box>
      </Box>
      <ConfirmDialog
        open={confirmOpen}
        title="Finish and take the bike back?"
        message="The bike is back. Any deposit refund is applied after a fleet admin approves the settlement."
        info={pendingValues ? `${rupeesWithSymbol(pendingValues.outstandingRentRupees * 100)} of rent is settled${net >= 0 ? ` and ${rupeesWithSymbol(net)} of deposit is refunded` : ' — the deposit does not cover the rent owed'}. The bike goes to ${VEHICLE_STATE_LABEL[pendingValues.nextVehicleState]}.` : undefined}
        confirmLabel="Finish and take the bike back"
        tone="bad"
        dismissible={false}
        pending={save.isPending}
        onConfirm={() => { setConfirmOpen(false); if (pendingValues) save.mutate(pendingValues); }}
        onCancel={() => setConfirmOpen(false)}
      />
    </FormProvider>
  );
}