import type { Capabilities, Confidence, ConfirmScanBody, ScanResult } from '../../types';
import { checkChassis } from '../idnumbers';
import { ApiError, delay } from './client';

/** Mock half of the scan module — scans.ts picks between this and scans.live. */

const LOCKED_PASSWORD = 'RAVI1994';

const LOCKED_MESSAGE =
  'This PDF is locked. Enter its password: first 4 letters of the name in capitals and the year of birth, e.g. RAVI1994.';

function aadhaarFixture(): ScanResult {
  const f = { confidence: 'HIGH', source: 'SECURE_QR' } as const;
  return {
    scanId: crypto.randomUUID(),
    kind: 'AADHAAR',
    source: 'SECURE_QR',
    signature: 'VERIFIED',
    fields: {
      name: { value: 'Ravi Kumar', ...f },
      dateOfBirth: { value: '1994-03-15', ...f },
      gender: { value: 'MALE', ...f },
      permanentAddress: { value: '12 MG Road, Shanthinagar, Bengaluru, Karnataka 560027', ...f },
      aadhaarLast4: { value: '0124', ...f },
    },
    chassisCandidates: [],
    // The server adds this whenever the QR carries only the last 4 digits.
    warnings: [
      {
        code: 'AADHAAR_NUMBER_NOT_IN_QR',
        field: 'aadhaarNumber',
        message: 'The QR only holds the last 4 digits. Type the full number.',
      },
    ],
  };
}

function chassisFixture(value: string, source: ScanResult['source'], confidence: Confidence): ScanResult {
  const check = checkChassis(value);
  return {
    scanId: crypto.randomUUID(),
    kind: 'CHASSIS',
    source,
    signature: null,
    fields: { chassisNumber: { value: check.value, confidence, source } },
    chassisCandidates: [{ value: check.value, confidence, problems: check.problems }],
    warnings: [],
  };
}

export async function scanAadhaarFile(file: File, password?: string): Promise<ScanResult> {
  if (file.name.toLowerCase().includes('locked') && password !== LOCKED_PASSWORD) {
    const code = password ? 'PDF_PASSWORD_WRONG' : 'PDF_PASSWORD_REQUIRED';
    const message = password ? "That password didn't open the PDF." : LOCKED_MESSAGE;
    // Same shape the real 422 carries, so UI code branches on details.code in both modes.
    await delay(undefined);
    throw new ApiError(message, 422, 'password', { code });
  }
  return delay(aadhaarFixture());
}

export function parseChassis(lines: string[], _model?: string, deviceSource?: 'OCR'): Promise<ScanResult> {
  const line = lines[0] ?? '';
  if (!line.trim()) {
    return delay({ ...chassisFixture('', 'NONE', 'LOW'), fields: {}, chassisCandidates: [] });
  }
  // Typed text is trusted more than a device read, as on the server.
  return delay(
    deviceSource === 'OCR' ? chassisFixture(line, 'DEVICE_OCR', 'MEDIUM') : chassisFixture(line, 'NONE', 'HIGH'),
  );
}

/**
 * Server OCR is always LOW and offers up to three readings, as the real
 * endpoint does. A file named like an RC also carries the registration.
 */
export function scanChassisFile(file: File, _model?: string): Promise<ScanResult> {
  const base = chassisFixture('MD2A11CZ0NWA12345', 'OCR', 'LOW');
  const fields: ScanResult['fields'] = { ...base.fields };
  if (/(^|[^a-z])rc([^a-z]|$)/i.test(file.name)) {
    fields.registrationNumber = { value: 'KA01AB1234', confidence: 'LOW', source: 'OCR' };
  }
  return delay({
    ...base,
    fields,
    chassisCandidates: [
      ...base.chassisCandidates,
      { value: 'MD2A11CZ0NWA12346', confidence: 'LOW', problems: [] },
      { value: 'MD2A11CZ0NWA1234B', confidence: 'LOW', problems: [] },
    ],
    warnings: [{ code: 'READ_FROM_PHOTO', field: null, message: 'Read from the photo \u2014 compare it with the plate.' }],
  });
}

export function confirmScan(_scanId: string, _body: ConfirmScanBody): Promise<void> {
  return delay(undefined);
}

export function getScanCapabilities(): Promise<Capabilities> {
  return delay({ ocr: true, storage: false });
}
