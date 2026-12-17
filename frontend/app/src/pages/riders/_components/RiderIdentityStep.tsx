import { lazy, Suspense, useState, type ReactNode } from 'react';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useFormContext, useWatch } from 'react-hook-form';
import { DateField } from '../../../components/form/DateField';
import { SelectField } from '../../../components/form/SelectField';
import { StepSection } from '../../../components/StepSection';
import { VerifyField } from '../../../components/VerifyField';
import { MandatoryLabel } from '../../../components/form/MandatoryLabel';
import { ScanBadge } from '../../../components/ScanBadge';
import { digitsOnly } from '../../../lib/inputFormat';
import { GENDER_LABEL } from '../../../lib/labels';
import type { ScanResult } from '../../../types/scan';
import type { useRiderVerification } from './useRiderVerification';
import type { ScanPrefill } from './useScanPrefill';

// Its own chunk: the scan UI is fetched only when someone opens it.
const ScanAadhaarDialog = lazy(() => import('./ScanAadhaarDialog'));

interface Props {
  step: number;
  verification: ReturnType<typeof useRiderVerification>;
  scan: ScanPrefill;
  onScanApply: (result: ScanResult, opts?: { copyKept: boolean }) => void;
}

/**
 * Step 1 — Identity: Aadhaar (verified), name, permanent address.
 *
 * Aadhaar is the record the team actually trusts. The number goes through the
 * OTP round-trip like every other contact field, keeping the gate consistent.
 * Name and address are plain text fields on the same form.
 */
export function RiderIdentityStep({ step, verification, scan, onScanApply }: Props) {
  const { register, formState, setValue, control } = useFormContext();
  const [scanOpen, setScanOpen] = useState(false);

  const [aadhaarNumber, name, permanentAddress, dateOfBirth, gender] = useWatch({
    control, name: ['aadhaarNumber', 'name', 'permanentAddress', 'dateOfBirth', 'gender'],
  });
  const values = { aadhaarNumber, name, permanentAddress, dateOfBirth, gender };
  const aadhaarValue = aadhaarNumber ?? '';
  const aadhaarHint = scan.hintFor('aadhaarNumber');

  /** The field as-is, with the scan's badge under it while it still holds the scanned value. */
  const withBadge = (name: keyof typeof values, field: ReactNode, sx?: object) => {
    const scanned = scan.badgeFor(name);
    const current = String(values[name] ?? '').trim();
    return (
      <Box sx={sx}>
        {field}
        {scanned && current === scanned.value.trim() && (
          <Box sx={{ mt: 1 }}>
            <ScanBadge field={scanned} />
          </Box>
        )}
      </Box>
    );
  };

  /**
   * Keeps the label above a filled box. The text fields are uncontrolled, so
   * a value the scan sets never tells MUI the box is filled, and the label
   * sat on top of the text.
   */
  const shrinkWhenFilled = (name: keyof typeof values) => ({
    inputLabel: { shrink: String(values[name] ?? '') !== '' ? true : undefined },
  });

  const fieldError = (name: string) => {
    const err = formState.errors[name] as { message?: string } | undefined;
    return {
      error: Boolean(err),
      helperText: err?.message,
    };
  };

  const handleAadhaarChange = (next: string) => {
    // Aadhaar is twelve digits and nothing else, so the box refuses anything
    // else rather than colouring red once it has been typed.
    // Once a QR has given the last 4, a full number is checked against it as
    // soon as it is typed, and an error already showing clears as it is fixed.
    const value = digitsOnly(next, 12);
    const checkNow = Boolean(scan.qrLast4) && (value.length === 12 || Boolean(formState.errors.aadhaarNumber));
    setValue('aadhaarNumber', value, { shouldValidate: formState.isSubmitted || checkNow });
    verification.onValueChange('aadhaar');
  };

  return (
    <StepSection step={step} title="Identity" info="Aadhaar is the primary identity record.">
      <Box sx={{ display: 'grid', gap: 5 }}>
        <Box>
          <Button variant="outlined" onClick={() => setScanOpen(true)}>
            Scan Aadhaar
          </Button>
        </Box>
        {scanOpen && (
          <Suspense fallback={null}>
            <ScanAadhaarDialog open onClose={() => setScanOpen(false)} onApply={onScanApply} />
          </Suspense>
        )}

        <Box>
        <VerifyField
          label={<>01. Aadhaar number <MandatoryLabel /></>}
          value={aadhaarValue}
          onValueChange={handleAadhaarChange}
          code={verification.codeOf('aadhaar')}
          onCodeChange={(c) => verification.setCode('aadhaar', digitsOnly(c, 6))}
          state={verification.stateOf('aadhaar')}
          onSend={() => verification.send('aadhaar')}
          onVerify={() => verification.verify('aadhaar')}
          placeholder="12 digit Aadhaar number"
          codeLabel="OTP"
          maxLength={12}
          error={fieldError('aadhaarNumber').error ? fieldError('aadhaarNumber').helperText : undefined}
          note="The Aadhaar number will be verified via OTP sent to the linked mobile."
        />
        {aadhaarHint && (
          <Typography sx={{ fontSize: 12, color: 'grey.500', mt: 1 }}>
            {aadhaarHint}
            {scan.qrLast4 && ` (QR: ending ${scan.qrLast4})`}
          </Typography>
        )}
        </Box>

        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 5 }}>
          {withBadge('name', (
          <TextField
            label={<>Full name <MandatoryLabel /></>}
            placeholder="As on Aadhaar"
            {...register('name')}
            slotProps={shrinkWhenFilled('name')}
            error={fieldError('name').error}
            helperText={fieldError('name').helperText}
          />
          ))}

          {withBadge('permanentAddress', (
          <TextField
            label={<>Permanent address <MandatoryLabel /></>}
            placeholder="Address as per Aadhaar"
            {...register('permanentAddress')}
            slotProps={shrinkWhenFilled('permanentAddress')}
            error={fieldError('permanentAddress').error}
            helperText={fieldError('permanentAddress').helperText}
            // On the TextField, not the native input: `multiline` is not a
            // DOM attribute, and React warned about it on every render.
            multiline
            minRows={2}
          />
          ), { gridColumn: '1 / -1' })}

          {/* Both come off the Aadhaar card and neither is required. */}
          {withBadge('dateOfBirth', (
          <DateField
            label="Date of birth"
            value={(dateOfBirth as string) ?? ''}
            onChange={(next) => setValue('dateOfBirth', next, { shouldValidate: formState.isSubmitted })}
            error={fieldError('dateOfBirth').error}
            helperText={fieldError('dateOfBirth').helperText}
          />
          ))}
          {withBadge('gender', (
          <SelectField
            control={control}
            name="gender"
            label="Gender"
            options={[
              { value: '', label: 'Not stated' },
              { value: 'MALE', label: GENDER_LABEL.MALE },
              { value: 'FEMALE', label: GENDER_LABEL.FEMALE },
              { value: 'TRANSGENDER', label: GENDER_LABEL.TRANSGENDER },
            ]}
          />
          ))}
        </Box>
      </Box>
    </StepSection>
  );
}
