import { useCallback, useState, type RefObject } from 'react';
import type { FieldValues, Path, PathValue, Resolver, UseFormSetValue } from 'react-hook-form';
import { aadhaarLast4 } from '../../../lib/idnumbers';
import type { ScanField, ScanFieldKey, ScanResult } from '../../../types/scan';

/** Scan keys that are also fields on the onboarding form. */
const FORM_FIELDS = ['name', 'dateOfBirth', 'gender', 'permanentAddress', 'aadhaarNumber'] as const;
type PrefillField = (typeof FORM_FIELDS)[number];

export const QR_LAST4_MISMATCH = "The number doesn't match the QR's last 4 digits.";

/** True when a full 12-digit number is typed and its last 4 disagree with the QR's. */
export function mismatchesQr(aadhaar: string, qrLast4: string | null): boolean {
  const v = aadhaar.trim();
  return Boolean(qrLast4) && /^\d{12}$/.test(v) && aadhaarLast4(v) !== qrLast4;
}

/**
 * Wraps the form's resolver so a typed Aadhaar that disagrees with the scanned
 * QR is an error like any other — it shows on the field and blocks submit.
 * The ref is read at validation time, so the resolver can be built once.
 */
export function withQrLast4Check<T extends FieldValues, C, O>(
  base: Resolver<T, C, O>,
  qrLast4Ref: RefObject<string | null>,
): Resolver<T, C, O> {
  return async (values, context, options) => {
    const result = await base(values, context, options);
    const typed = String((values as Record<string, unknown>).aadhaarNumber ?? '');
    if (result.errors.aadhaarNumber || !mismatchesQr(typed, qrLast4Ref.current)) return result;
    return {
      values: {},
      errors: { ...result.errors, aadhaarNumber: { type: 'qrLast4', message: QR_LAST4_MISMATCH } },
    } as Awaited<ReturnType<Resolver<T, C, O>>>;
  };
}

/**
 * What an Aadhaar scan put into the onboarding form, and what the operator
 * changed afterwards. `editedFields` is what `confirmScan` reports back, so the
 * server can learn which reads people had to correct.
 */
export function useScanPrefill<T extends FieldValues>(
  setValue: UseFormSetValue<T>,
  /** Mirrors `qrLast4` for the resolver, which runs outside render. */
  qrLast4Ref?: RefObject<string | null>,
) {
  const [result, setResult] = useState<ScanResult | null>(null);

  const apply = useCallback(
    (next: ScanResult) => {
      if (qrLast4Ref) qrLast4Ref.current = next.fields.aadhaarLast4?.value ?? null;
      setResult(next);
      for (const key of FORM_FIELDS) {
        const field = next.fields[key];
        if (field) {
          setValue(key as Path<T>, field.value as PathValue<T, Path<T>>, { shouldDirty: true, shouldValidate: true });
        }
      }
    },
    [setValue, qrLast4Ref],
  );

  const badgeFor = useCallback(
    (key: ScanFieldKey): ScanField | null => {
      if (!result || !(FORM_FIELDS as readonly string[]).includes(key)) return null;
      return result.fields[key] ?? null;
    },
    [result],
  );

  const editedFields = useCallback(
    (values: Partial<Record<PrefillField, unknown>>): string[] => {
      if (!result) return [];
      return FORM_FIELDS.filter((key) => {
        const field = result.fields[key];
        return field && String(values[key] ?? '').trim() !== field.value.trim();
      });
    },
    [result],
  );

  /** The scan's own note about a field, e.g. that the QR held only the last 4 digits. */
  const hintFor = useCallback(
    (key: ScanFieldKey): string | null => result?.warnings.find((w) => w.field === key)?.message ?? null,
    [result],
  );

  return {
    apply,
    scanId: result?.scanId ?? null,
    badgeFor,
    hintFor,
    editedFields,
    qrLast4: result?.fields.aadhaarLast4?.value ?? null,
  };
}

export type ScanPrefill = ReturnType<typeof useScanPrefill>;
