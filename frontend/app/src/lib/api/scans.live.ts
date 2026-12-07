import type { AadhaarCopyLink, Capabilities, ConfirmScanBody, ScanResult } from '../../types';
import { request } from './client';

/** The scan endpoints against the real API. The JSON is the type. */

export function scanAadhaarFile(file: File, password?: string, keepCopy?: boolean): Promise<ScanResult> {
  return request<ScanResult>('/scans/aadhaar', {
    method: 'POST',
    file,
    fields: { password, keepCopy: keepCopy ? 'true' : undefined },
  });
}

/** A short-lived link to the masked copy kept for a rider (admins only; 404 when none is kept). */
export function getAadhaarCopyUrl(riderId: string): Promise<AadhaarCopyLink> {
  return request<AadhaarCopyLink>(`/riders/${encodeURIComponent(riderId)}/aadhaar-copy`);
}

/**
 * Chassis text. Typed text omits `deviceSource`, so the server treats it as
 * typed (high confidence); pass 'OCR' only for lines a device read.
 */
export function parseChassis(lines: string[], model?: string, deviceSource?: 'OCR'): Promise<ScanResult> {
  return request<ScanResult>('/scans/chassis/parse', {
    method: 'POST',
    query: { model },
    body: deviceSource ? { textLines: lines, deviceSource } : { textLines: lines },
  });
}

/** A photo of the chassis plate or the RC; `model` lets the server check the maker prefix. */
export function scanChassisFile(file: File, model?: string): Promise<ScanResult> {
  return request<ScanResult>('/scans/chassis', { method: 'POST', file, query: { model } });
}

export function confirmScan(scanId: string, body: ConfirmScanBody): Promise<void> {
  return request<void>(`/scans/${encodeURIComponent(scanId)}/confirm`, { method: 'POST', body });
}

export function getScanCapabilities(): Promise<Capabilities> {
  return request<Capabilities>('/scans/capabilities');
}
