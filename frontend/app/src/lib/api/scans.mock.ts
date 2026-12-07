import type { Capabilities, ConfirmScanBody, ScanResult } from '../../types';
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
    warnings: [],
  };
}

function chassisFixture(value: string, source: ScanResult['source']): ScanResult {
  return {
    scanId: crypto.randomUUID(),
    kind: 'CHASSIS',
    source,
    signature: null,
    fields: { chassisNumber: { value, confidence: 'HIGH', source } },
    chassisCandidates: [{ value, confidence: 'HIGH', problems: [] }],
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

export function parseChassis(lines: string[], _model?: string): Promise<ScanResult> {
  const value = (lines[0] ?? '').replace(/\s+/g, '').toUpperCase();
  return delay(value ? chassisFixture(value, 'DEVICE_OCR') : { ...chassisFixture('', 'NONE'), fields: {}, chassisCandidates: [] });
}

export function scanChassisFile(_file: File, _model?: string): Promise<ScanResult> {
  return delay(chassisFixture('MD2A11CZ0NWA12345', 'OCR'));
}

export function confirmScan(_scanId: string, _body: ConfirmScanBody): Promise<void> {
  return delay(undefined);
}

export function getScanCapabilities(): Promise<Capabilities> {
  return delay({ ocr: true, storage: false });
}
