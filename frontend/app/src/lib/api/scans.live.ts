import type { Capabilities, ConfirmScanBody, ScanResult } from '../../types';
import { request } from './client';

/** The scan endpoints against the real API. The JSON is the type. */

export function scanAadhaarFile(file: File, password?: string): Promise<ScanResult> {
  return request<ScanResult>('/scans/aadhaar', { method: 'POST', file, fields: { password } });
}

/** Typed or device-read chassis text. */
export function parseChassis(lines: string[], model?: string): Promise<ScanResult> {
  return request<ScanResult>('/scans/chassis/parse', {
    method: 'POST',
    query: { model },
    body: { textLines: lines, deviceSource: 'OCR' },
  });
}

/** A photo of the chassis plate. The endpoint arrives with the chassis OCR work. */
export function scanChassisFile(file: File, model?: string): Promise<ScanResult> {
  return request<ScanResult>('/scans/chassis', { method: 'POST', file, query: { model } });
}

export function confirmScan(scanId: string, body: ConfirmScanBody): Promise<void> {
  return request<void>(`/scans/${encodeURIComponent(scanId)}/confirm`, { method: 'POST', body });
}

export function getScanCapabilities(): Promise<Capabilities> {
  return request<Capabilities>('/scans/capabilities');
}
