import type { AadhaarCopyLink, Capabilities, Confidence, ConfirmScanBody, ScanResult } from '../../types';
import { checkChassis } from '../idnumbers';
import { ApiError, delay } from './client';

/** Mock half of the scan module — scans.ts picks between this and scans.live. */

const LOCKED_PASSWORD = 'RAVI1994';

/**
 * The fixtures below never look inside the file, so every upload "reads" the
 * same card or plate. Said on every file scan, so nobody trying the demo with
 * their own document mistakes the sample for what the scanner found.
 */
export const DEMO_SAMPLE_MESSAGE = 'Demo mode: these are sample details, not read from your file.';
const DEMO_SAMPLE = { code: 'DEMO_SAMPLE', field: null, message: DEMO_SAMPLE_MESSAGE };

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
      DEMO_SAMPLE,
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

/** Set once a photo is scanned with keepCopy, so the demo can then "view" a copy. */
let copyKept = false;

export async function scanAadhaarFile(file: File, password?: string, keepCopy?: boolean): Promise<ScanResult> {
  if (file.name.toLowerCase().includes('locked') && password !== LOCKED_PASSWORD) {
    const code = password ? 'PDF_PASSWORD_WRONG' : 'PDF_PASSWORD_REQUIRED';
    const message = password ? "That password didn't open the PDF." : LOCKED_MESSAGE;
    // Same shape the real 422 carries, so UI code branches on details.code in both modes.
    await delay(undefined);
    throw new ApiError(message, 422, 'password', { code });
  }
  const result = aadhaarFixture();
  if (keepCopy) {
    if (file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf')) {
      result.warnings.push({
        code: 'COPY_NOT_KEPT',
        field: null,
        message: 'Copies are kept only for photos of the card.',
      });
    } else {
      copyKept = true;
    }
  }
  return delay(result);
}

export async function getAadhaarCopyUrl(_riderId: string): Promise<AadhaarCopyLink> {
  if (!copyKept) {
    await delay(undefined);
    throw new ApiError('No copy is kept for this rider.', 404);
  }
  return delay({ url: 'about:blank#aadhaar-copy-demo', expiresInSeconds: 300 });
}

export function parseChassis(lines: string[], _model?: string, deviceSource?: 'OCR'): Promise<ScanResult> {
  const line = lines[0] ?? '';
  if (!line.trim()) {
    return delay({ ...chassisFixture('', 'NONE', 'LOW'), fields: {}, chassisCandidates: [] });
  }
  // Typed text is trusted; a device read is OCR and LOW, as on the server.
  return delay(
    deviceSource === 'OCR' ? chassisFixture(line, 'DEVICE_OCR', 'LOW') : chassisFixture(line, 'NONE', 'HIGH'),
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
    warnings: [
      DEMO_SAMPLE,
      { code: 'READ_FROM_PHOTO', field: null, message: 'Read from the photo \u2014 compare it with the plate.' },
    ],
  });
}

export function confirmScan(_scanId: string, _body: ConfirmScanBody): Promise<void> {
  return delay(undefined);
}

/**
 * Everything on, deliberately: the demo shows every scan feature (photo OCR
 * and kept copies), whatever a real deployment has switched on.
 */
export function getScanCapabilities(): Promise<Capabilities> {
  return delay({ ocr: true, storage: true });
}
