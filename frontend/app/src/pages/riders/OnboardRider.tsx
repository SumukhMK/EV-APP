import { useEffect, useRef, useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Snackbar from '@mui/material/Snackbar';
import { FormProvider, useForm, useWatch } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import { PageHeader } from '../../components/PageHeader';
import { Panel } from '../../components/Panel';
import { Mono } from '../../components/Mono';
import { DefinitionList } from '../../components/DefinitionList';
import { InfoTip } from '../../components/InfoTip';
import { onboardRider } from '../../lib/api/riders';
import { confirmScan } from '../../lib/api/scans';
import { ApiError } from '../../lib/api/client';
import { invalidateRiders } from '../../lib/invalidate';
import {
  ONBOARD_RIDER_DEFAULTS,
  onboardRiderSchema,
  type OnboardRiderValues,
} from '../../lib/schemas/rider';
import { rupeesWithSymbol } from '../../lib/format';
import { BILLING_DAY_LABEL, PAYMENT_METHOD_LABEL } from '../../lib/labels';
import { useRiderVerification } from './_components/useRiderVerification';
import { RiderIdentityStep } from './_components/RiderIdentityStep';
import { COPY_NOT_LINKED, useScanPrefill, withQrLast4Check } from './_components/useScanPrefill';
import type { ScanResult } from '../../types/scan';
import { RiderContactStep } from './_components/RiderContactStep';
import { RiderAddressStep } from './_components/RiderAddressStep';
import { RiderCommercialStep } from './_components/RiderCommercialStep';
import { shakeStyles } from '../../hooks/useShakeValidation';

/**
 * A rider joins the register ACTIVE with KYC pending and no bike. The form
 * offers no status, no KYC and no bike field for that reason — all three are
 * consequences of a workflow step, not things typed in here. A rider can
 * exist with nothing to ride; assignment is screen 10, offered as the next
 * action once the rider exists.
 *
 * Same reasoning as AddVehicle landing a bike as INDUCTED.
 */
/** Which section each field lives in, in the order the sections appear. */
const FIELD_STEP: Record<keyof OnboardRiderValues, number> = {
  aadhaarNumber: 1, name: 1, permanentAddress: 1, dateOfBirth: 1, gender: 1,
  phone: 2, whatsappNumber: 2, alternateNumber1: 2,
  localAddress: 3, state: 3, city: 3, pinCode: 3, panNumber: 3, drivingLicence: 3,
  workingPlatform: 4, platformRiderId: 4, planRupees: 4, billingDay: 4, paymentDay: 4,
  paymentMode: 4, depositRupees: 4, depositPaidRupees: 4, onboardedOn: 4,
};
const STEP_ORDER = Object.keys(FIELD_STEP) as (keyof OnboardRiderValues)[];

export function OnboardRider() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [banner, setBanner] = useState<string | null>(null);
  // The confirmation the operator sees on this screen before it routes to the
  // new rider's record. Held here, not passed as navigation state, so the
  // message is on screen before the route changes.
  const [success, setSuccess] = useState<{ message: string; riderId: string } | null>(null);
  const verification = useRiderVerification();

  // The last 4 digits an Aadhaar QR carried, if one was scanned. A ref, because
  // the resolver reads it at validation time and is built once.
  const qrLast4Ref = useRef<string | null>(null);
  // oxlint-disable-next-line react/refs -- the ref is handed over, not read; the resolver reads it during validation.
  const [resolver] = useState(() => withQrLast4Check(zodResolver(onboardRiderSchema), qrLast4Ref));

  const form = useForm<OnboardRiderValues>({
    resolver,
    defaultValues: ONBOARD_RIDER_DEFAULTS,
    mode: 'onBlur',
  });

  const scan = useScanPrefill(form.setValue, form.getValues, qrLast4Ref);
  const applyScan = (result: ScanResult, opts?: { copyKept: boolean }) => {
    const touched = scan.apply(result, opts?.copyKept ?? false);
    if (touched.includes('aadhaarNumber')) verification.onValueChange('aadhaar');
  };
  // Said on the rider's record when the kept Aadhaar copy could not be tied to them.
  const [copyNotice, setCopyNotice] = useState<string | null>(null);

  // A number typed before the scan is checked against the QR as soon as the
  // QR's last 4 arrive, rather than at submit.
  const { trigger, getValues } = form;
  useEffect(() => {
    if (scan.qrLast4 && /^\d{12}$/.test(getValues('aadhaarNumber') ?? '')) void trigger('aadhaarNumber');
  }, [scan.qrLast4, trigger, getValues]);

  const save = useMutation({
    mutationFn: (values: OnboardRiderValues) =>
      onboardRider({
        // Identity — step 1.
        aadhaarNumber: values.aadhaarNumber,
        name: values.name,
        permanentAddress: values.permanentAddress,
        dateOfBirth: values.dateOfBirth || null,
        gender: values.gender || null,
        // Contact — step 2.
        phone: values.phone,
        whatsappNumber: values.whatsappNumber,
        alternateNumber1: values.alternateNumber1,
        // Address — step 3.
        localAddress: values.localAddress,
        city: values.city,
        state: values.state,
        pinCode: values.pinCode,
        // No longer collected: the form asks for a state and a city instead.
        locationCoordinates: null,
        // Documents — step 3, optional.
        panNumber: values.panNumber || null,
        drivingLicence: values.drivingLicence || null,
        // Commercial — step 4.
        workingPlatform: values.workingPlatform,
        platformRiderId: values.platformRiderId || null,
        // Rupees at the desk, paise on the wire. Converted once, here.
        planAmount: values.planRupees * 100,
        billingDay: values.billingDay,
        // Retained as a legacy preference; the billing engine uses billingDay.
        paymentDay: values.billingDay,
        paymentMode: values.paymentMode,
        depositPlan: values.depositRupees * 100,
        depositPaid: values.depositPaidRupees * 100,
        onboardedOn: values.onboardedOn,
        verification: verification.asRequest(),
        vehicleId: null,
      }),
    onSuccess: () => invalidateRiders(queryClient),
    onError: (error) => {
      if (error instanceof ApiError && error.field) {
        form.setError(error.field as keyof OnboardRiderValues, { message: error.message });
      } else {
        setBanner(error instanceof Error ? error.message : 'Could not onboard the rider');
      }
    },
  });

  /**
   * Take the operator to the first thing that is wrong. The form is four
   * sections long; a refused submit that only reddened a field below the
   * fold looked like nothing happened. Scrolls the first red field into
   * view, shakes it, and puts the cursor in it. The section is the target
   * only when nothing is red — the verification gate has no field of its own.
   */
  const goToProblem = (step: number) => {
    // The error props land on the fields after the submit handler returns,
    // so the first red field is looked up on the next tick.
    setTimeout(() => {
      const invalid = document.querySelector<HTMLElement>('form [aria-invalid="true"]');
      const target = invalid?.closest('.MuiFormControl-root') ?? invalid;
      if (target) {
        target.scrollIntoView?.({ behavior: 'smooth', block: 'center' });
        target.classList.add('shake-field');
        setTimeout(() => target.classList.remove('shake-field'), 600);
        invalid?.focus?.();
        return;
      }
      const section = document.getElementById(`step-${step}`);
      section?.scrollIntoView?.({ behavior: 'smooth', block: 'start' });
      section?.classList.add('shake-field');
      setTimeout(() => section?.classList.remove('shake-field'), 600);
    }, 0);
  };

  const submit = form.handleSubmit(
    async (values) => {
      setBanner(null);
      if (!verification.allVerified) {
        // Aadhaar is step 1, the three numbers are step 2.
        const first = verification.outstanding[0];
        setBanner('Verify the Aadhaar number and all three mobile numbers before onboarding.');
        goToProblem(first === 'aadhaar' ? 1 : 2);
        return;
      }
      // Errors are shown by the mutation's onError; see AddVehicle for the same shape.
      const created = await save.mutateAsync(values).catch(() => null);
      if (!created) return;
      // Tell the server which scanned values the operator kept. Best effort,
      // tried twice: the rider is saved either way, so a failure is logged —
      // and, when a masked copy was kept, said, because an unconfirmed copy
      // is not on the rider's record and is removed after a day.
      const scanId = scan.scanId;
      if (scanId) {
        const editedFields = scan.editedFields(values);
        const copyKept = scan.copyKept;
        const body = { riderId: created.id, editedFields };
        Promise.resolve()
          .then(() => confirmScan(scanId, body))
          .catch(() => confirmScan(scanId, body))
          .catch((e) => {
            console.error('Could not confirm the Aadhaar scan', e);
            if (copyKept) setCopyNotice(COPY_NOT_LINKED);
          });
      }
      // Confirm on this screen first; the Snackbar's close routes to the record.
      setSuccess({ message: `${created.name} onboarded as ${created.id}`, riderId: created.id });
    },
    (errors) => {
      const first = STEP_ORDER.find((name) => name in errors) ?? null;
      const step = first ? FIELD_STEP[first] : 1;
      const count = Object.keys(errors).length;
      setBanner(count === 1
        ? 'One field needs attention — it is marked below.'
        : `${count} fields need attention — the first is marked below.`);
      goToProblem(step);
    },
  );

  // The summary reads the live form rather than a second copy of the state,
  // so it cannot disagree with the fields above it.
  const preview = useWatch({ control: form.control });

  return (
    <FormProvider {...form}>
      <Box component="form" onSubmit={submit} noValidate sx={shakeStyles}>
        <PageHeader
          section="Riders"
          title="Onboard rider"
          actions={
            <>
              <Button color="inherit" component={Link} to="/riders">
                Cancel
              </Button>
              <Button type="submit" disabled={save.isPending || Boolean(success)}>
                {save.isPending ? 'Onboarding…' : 'Onboard rider'}
              </Button>
            </>
          }
        />

        {banner && (
          <Alert severity="error" variant="outlined" sx={{ mt: 5 }}>
            {banner}
          </Alert>
        )}
        {copyNotice && (
          <Alert severity="warning" variant="outlined" sx={{ mt: 5 }}>
            {copyNotice}
          </Alert>
        )}

        {/* The confirmation the operator sees before the screen routes to the
            new rider's record. Closing it — by timeout or by hand — is what
            moves on, so the message is never skipped. */}
        <Snackbar
          open={Boolean(success)}
          autoHideDuration={1600}
          onClose={() => {
            if (success) navigate(`/riders/${success.riderId}`, copyNotice ? { state: { notice: copyNotice } } : undefined);
          }}
          message={success?.message}
          anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}
        />

        <Box sx={{ display: 'grid', gap: 5, mt: 5 }}>
          {/* Form column + sticky review sidebar — same split as the detail pages. */}
          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', lg: 'minmax(0, 1fr) 372px' },
              gap: 5,
              alignItems: 'start',
            }}
          >
            {/* The steps, top to bottom. All stay visible and editable — the
                number is orientation, not a gate (see StepSection). */}
            <Box sx={{ display: 'grid', gap: 5 }}>
              {/* Step 1: Identity — Aadhaar + name + permanent address */}
              <RiderIdentityStep step={1} verification={verification} scan={scan} onScanApply={applyScan} />

              {/* Step 2: Contact — four verified numbers */}
              <RiderContactStep step={2} verification={verification} />

              {/* Step 3: Address — local address, city/state/PIN, documents */}
              <RiderAddressStep step={3} />

              {/* Step 4: Commercial — platform, plan, rent cycle, deposit */}
              <RiderCommercialStep step={4} />
            </Box>

            {/* Review sidebar — sticky, so the operator sees the result of
                every keystroke without scrolling back up. */}
            <Box sx={{ position: { lg: 'sticky' }, top: { lg: 5 }, display: 'grid', gap: 5 }}>
              <Panel
                label={<>Summary <InfoTip title="The rider id is generated on deployment. A rider joins the register with no bike and KYC pending — a bike is assigned from their record afterwards, and a pending KYC does not block the assignment." /></>}
              >
                <DefinitionList
                  columns={2}
                  items={[
                    { label: 'Name', value: preview.name || '—' },
                    {
                      label: 'Aadhaar',
                      value: (
                        <Mono sx={{ fontSize: 13 }}>
                          {verification.stateOf('aadhaar') === 'VERIFIED'
                            ? 'Verified'
                            : 'Not verified'}
                        </Mono>
                      ),
                    },
                    { label: 'Phone', value: <Mono sx={{ fontSize: 13 }}>{preview.phone || '—'}</Mono> },
                    {
                      label: 'Weekly rent',
                      value: (
                        <Mono sx={{ fontSize: 13 }}>
                          {preview.planRupees ? rupeesWithSymbol(preview.planRupees * 100) : '—'}
                        </Mono>
                      ),
                    },
                    {
                      label: 'Rent cycle',
                      value: preview.billingDay ? `${BILLING_DAY_LABEL[preview.billingDay]} cycle` : '—',
                    },
                    {
                      label: 'Deposit',
                      value: (
                        <Mono sx={{ fontSize: 13 }}>
                          {rupeesWithSymbol((preview.depositRupees ?? 0) * 100)}
                        </Mono>
                      ),
                    },
                    {
                      label: 'Mode of payment',
                      value: preview.paymentMode ? PAYMENT_METHOD_LABEL[preview.paymentMode] : '—',
                    },
                    {
                      label: 'Platform',
                      value: preview.workingPlatform || '—',
                    },
                    {
                      label: 'KYC',
                      // Nothing is verified at onboarding; KYC is decided later on the rider record.
                      value: 'Pending',
                    },
                    { label: 'Bike', value: 'Assigned separately' },
                  ]}
                />
              </Panel>

            </Box>
          </Box>
        </Box>
      </Box>
    </FormProvider>
  );
}
