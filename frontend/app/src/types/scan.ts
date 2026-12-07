import type { ChassisProblem } from '../lib/idnumbers';

/** Mirrors backend ScanResult and its parts; the JSON is the type. */
export type ScanSource = 'SECURE_QR' | 'OLD_QR' | 'PDF_TEXT' | 'OCR' | 'DEVICE_QR' | 'DEVICE_OCR' | 'NONE';
export type Confidence = 'HIGH' | 'MEDIUM' | 'LOW';
export type ScanKind = 'AADHAAR' | 'CHASSIS';
export type SignatureStatus = 'VERIFIED' | 'NOT_VERIFIED' | 'NOT_SIGNED';

/** Form field keys a scan can pre-fill; also all `editedFields` may name. */
export type ScanFieldKey =
  | 'name'
  | 'dateOfBirth'
  | 'gender'
  | 'permanentAddress'
  | 'aadhaarNumber'
  | 'aadhaarLast4'
  | 'chassisNumber'
  | 'registrationNumber';

export interface ScanField {
  value: string;
  confidence: Confidence;
  source: ScanSource;
}

/** `message` is shown as-is. */
export interface ScanWarning {
  code: string;
  field: string | null;
  message: string;
}

export interface ChassisCandidate {
  value: string;
  confidence: Confidence;
  /** Codes, as the server sends them; the UI words them with CHASSIS_PROBLEM_TEXT. */
  problems: ChassisProblem[];
}

export interface ScanResult {
  scanId: string | null;
  kind: ScanKind;
  source: ScanSource;
  /** Null unless the source was an Aadhaar QR. */
  signature: SignatureStatus | null;
  fields: Partial<Record<ScanFieldKey, ScanField>>;
  chassisCandidates: ChassisCandidate[];
  warnings: ScanWarning[];
}

export interface AadhaarCopyLink {
  url: string;
  expiresInSeconds: number;
}

export interface Capabilities {
  ocr: boolean;
  storage: boolean;
}

/** Ids are the public codes the API returns: a rider's `id` (its code) or a vehicle's `id` (registry id). */
export interface ConfirmScanBody {
  riderId?: string;
  vehicleId?: string;
  editedFields: string[];
}

/** Codes in `ApiError.details.code` for a locked e-Aadhaar PDF. */
export const PDF_PASSWORD_REQUIRED = 'PDF_PASSWORD_REQUIRED';
export const PDF_PASSWORD_WRONG = 'PDF_PASSWORD_WRONG';
