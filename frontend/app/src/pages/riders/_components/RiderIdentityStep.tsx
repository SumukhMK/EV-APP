import Box from '@mui/material/Box';
import TextField from '@mui/material/TextField';
import { useFormContext } from 'react-hook-form';
import { DateField } from '../../../components/form/DateField';
import { SelectField } from '../../../components/form/SelectField';
import { StepSection } from '../../../components/StepSection';
import { VerifyField } from '../../../components/VerifyField';
import { MandatoryLabel } from '../../../components/form/MandatoryLabel';
import { digitsOnly } from '../../../lib/inputFormat';
import type { useRiderVerification } from './useRiderVerification';

interface Props {
  step: number;
  verification: ReturnType<typeof useRiderVerification>;
}

/**
 * Step 1 — Identity: Aadhaar (verified), name, permanent address.
 *
 * Aadhaar is the record the team actually trusts. The number goes through the
 * OTP round-trip like every other contact field, keeping the gate consistent.
 * Name and address are plain text fields on the same form.
 */
export function RiderIdentityStep({ step, verification }: Props) {
  const { register, formState, setValue, watch, control } = useFormContext();

  const aadhaarValue = watch('aadhaarNumber') ?? '';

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
    setValue('aadhaarNumber', digitsOnly(next, 12), { shouldValidate: formState.isSubmitted });
    verification.onValueChange('aadhaar');
  };

  return (
    <StepSection step={step} title="Identity" info="Aadhaar is the primary identity record.">
      <Box sx={{ display: 'grid', gap: 5 }}>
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

        <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 5 }}>
          <TextField
            label={<>Full name <MandatoryLabel /></>}
            placeholder="As on Aadhaar"
            {...register('name')}
            error={fieldError('name').error}
            helperText={fieldError('name').helperText}
          />

          <TextField
            label={<>Permanent address <MandatoryLabel /></>}
            placeholder="Address as per Aadhaar"
            {...register('permanentAddress')}
            error={fieldError('permanentAddress').error}
            helperText={fieldError('permanentAddress').helperText}
            // On the TextField, not the native input: `multiline` is not a
            // DOM attribute, and React warned about it on every render.
            multiline
            minRows={2}
            sx={{ gridColumn: { xs: '1 / -1', sm: '1 / -1' } }}
          />

          {/* Both come off the Aadhaar card and neither is required. */}
          <DateField
            label="Date of birth"
            value={(watch('dateOfBirth') as string) ?? ''}
            onChange={(next) => setValue('dateOfBirth', next, { shouldValidate: formState.isSubmitted })}
            error={fieldError('dateOfBirth').error}
            helperText={fieldError('dateOfBirth').helperText}
          />
          <SelectField
            control={control}
            name="gender"
            label="Gender"
            options={[
              { value: '', label: 'Not stated' },
              { value: 'MALE', label: 'Male' },
              { value: 'FEMALE', label: 'Female' },
              { value: 'TRANSGENDER', label: 'Transgender' },
            ]}
          />
        </Box>
      </Box>
    </StepSection>
  );
}
