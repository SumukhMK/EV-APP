import { useCallback, useState, type RefObject } from 'react';
import type { FieldValues, Path, PathValue, Resolver, UseFormGetValues, UseFormSetValue } from 'react-hook-form';
import { aadhaarLast4 } from '../../../lib/idnumbers';
import { placeFromAddress } from '../../../lib/indiaPlaces';
import type { ScanField, ScanFieldKey, ScanResult } from '../../../types/scan';

/** Scan keys that are also fields on the onboarding form. */
const FORM_FIELDS = ['name', 'dateOfBirth', 'gender', 'permanentAddress', 'aadhaarNumber'] as const;
type PrefillField = (typeof FORM_FIELDS)[number];
/** Address-step fields worked out from the scanned address, not read as fields of their own. */
const PLACE_FIELDS = ['state', 'city', 'pinCode'] as const;
type PlaceField = (typeof PLACE_FIELDS)[number];

/** What a scan puts in each form field: its own fields, plus the state, city and PIN its address names. */
function formValues(r: ScanResult | null): Partial<Record<PrefillField | PlaceField, string>> {
  if (!r) return {};
  const out: Partial<Record<PrefillField | PlaceField, string>> = {};
  for (const key of FORM_FIELDS) {
    const v = r.fields[key]?.value;
    if (v) out[key] = v;
  }
  return { ...out, ...placeFromAddress(r.fields.permanentAddress?.value) };
}

export const QR_LAST4_MISMATCH = "The number doesn't match the QR's last 4 digits.";

/** Shown when the scan that kept a masked copy could not be confirmed against the saved rider. */
export const COPY_NOT_LINKED =
  "The rider is saved, but the kept Aadhaar copy couldn't be linked to them, so it will be removed in a day.";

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
  getValues: UseFormGetValues<T>,
  /** Mirrors `qrLast4` for the resolver, which runs outside render. */
  qrLast4Ref?: RefObject<string | null>,
) {
  const [result, setResult] = useState<ScanResult | null>(null);
  // Whether the applied scan stored a masked copy, so a failed confirm can say it was not linked.
  const [copyKept, setCopyKept] = useState(false);

  /**
   * Puts a scan into the form, with the state, city and PIN its address
   * names on the address step. A second scan replaces the first: a field the
   * first one filled and this one does not is emptied — while it still holds
   * what the first scan put there — so the form never mixes two people's
   * cards. A field staff changed since is left alone.
   *
   * @returns the form fields this scan set or emptied
   */
  const apply = useCallback(
    (next: ScanResult, kept = false): Array<PrefillField | PlaceField> => {
      if (qrLast4Ref) qrLast4Ref.current = next.fields.aadhaarLast4?.value ?? null;
      const before = formValues(result);
      const after = formValues(next);
      const keys = [...FORM_FIELDS, ...PLACE_FIELDS];
      const touched: Array<PrefillField | PlaceField> = [];
      for (const key of keys) {
        const old = before[key];
        if (after[key] || !old) continue;
        if (String(getValues(key as Path<T>) ?? '').trim() === old.trim()) {
          setValue(key as Path<T>, '' as PathValue<T, Path<T>>, { shouldDirty: true });
          touched.push(key);
        }
      }
      setResult(next);
      setCopyKept(kept);
      for (const key of keys) {
        const value = after[key];
        if (value) {
          setValue(key as Path<T>, value as PathValue<T, Path<T>>, { shouldDirty: true, shouldValidate: true });
          touched.push(key);
        }
      }
      return touched;
    },
    [setValue, getValues, qrLast4Ref, result],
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
    copyKept,
    badgeFor,
    hintFor,
    editedFields,
    qrLast4: result?.fields.aadhaarLast4?.value ?? null,
  };
}

export type ScanPrefill = ReturnType<typeof useScanPrefill>;
