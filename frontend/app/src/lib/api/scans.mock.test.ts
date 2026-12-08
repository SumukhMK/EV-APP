import { describe, expect, it } from 'vitest';
import { ApiError } from './client';
import * as scans from './scans.mock';

const pdf = (name: string) => new File(['%PDF'], name, { type: 'application/pdf' });

describe('scans mock', () => {
  it('returns the Ravi Kumar fixture for an ordinary file', async () => {
    const r = await scans.scanAadhaarFile(pdf('card.pdf'));
    expect(r.kind).toBe('AADHAAR');
    expect(r.source).toBe('SECURE_QR');
    expect(r.signature).toBe('VERIFIED');
    expect(r.fields.name?.value).toBe('Ravi Kumar');
    expect(r.fields.aadhaarLast4?.value).toBe('0124');
  });

  it('rejects a locked pdf like the real 422, so the UI can branch on details.code', async () => {
    const err = await scans.scanAadhaarFile(pdf('locked.pdf')).catch((e) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect(err.status).toBe(422);
    expect(err.field).toBe('password');
    expect(err.details).toEqual({ code: 'PDF_PASSWORD_REQUIRED' });
  });

  it('says the password is wrong when one is given and it does not open the pdf', async () => {
    const err = await scans.scanAadhaarFile(pdf('locked.pdf'), 'nope').catch((e) => e);
    expect(err.details).toEqual({ code: 'PDF_PASSWORD_WRONG' });
  });

  it('opens a locked pdf with RAVI1994', async () => {
    const r = await scans.scanAadhaarFile(pdf('locked.pdf'), 'RAVI1994');
    expect(r.fields.name?.value).toBe('Ravi Kumar');
  });

  it('parses chassis lines into a candidate', async () => {
    const r = await scans.parseChassis(['MD2A11CZ0NWA12345']);
    expect(r.kind).toBe('CHASSIS');
    expect(r.fields.chassisNumber?.value).toBe('MD2A11CZ0NWA12345');
  });

  it('treats typed chassis text as HIGH with no device source', async () => {
    const r = await scans.parseChassis(['MD2A11CZ0NWA12345']);
    expect(r.source).toBe('NONE');
    expect(r.fields.chassisNumber?.confidence).toBe('HIGH');
  });

  it('marks a device read LOW and reports realistic problems', async () => {
    const r = await scans.parseChassis(['MD2A11CZ0NW'], undefined, 'OCR');
    expect(r.source).toBe('DEVICE_OCR');
    expect(r.fields.chassisNumber?.confidence).toBe('LOW');
    expect(r.chassisCandidates[0].problems).toContain('LENGTH');
  });

  // The fixtures ignore the file, so a demo user uploading their own card
  // must be told the result is not theirs.
  it('labels an Aadhaar scan as sample data, not read from the file', async () => {
    const r = await scans.scanAadhaarFile(pdf('anyone.pdf'));
    expect(r.warnings).toContainEqual({ code: 'DEMO_SAMPLE', field: null, message: scans.DEMO_SAMPLE_MESSAGE });
  });

  it('labels a chassis photo scan as sample data, not read from the file', async () => {
    const r = await scans.scanChassisFile(new File(['x'], 'plate.jpg', { type: 'image/jpeg' }));
    expect(r.warnings).toContainEqual({ code: 'DEMO_SAMPLE', field: null, message: scans.DEMO_SAMPLE_MESSAGE });
  });

  it('does not label typed chassis text, which is echoed back as typed', async () => {
    const r = await scans.parseChassis(['MD2A11CZ0NWA12345']);
    expect(r.warnings.map((w) => w.code)).not.toContain('DEMO_SAMPLE');
  });

  it('reports capabilities and confirms with no value', async () => {
    expect(await scans.getScanCapabilities()).toEqual({ ocr: true, storage: true });
    await expect(scans.confirmScan('id', { riderId: 'r', editedFields: [] })).resolves.toBeUndefined();
  });
});
