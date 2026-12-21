import { beforeEach, describe, expect, it, vi } from 'vitest';
import { demoReceiptPdf } from './demoReceiptPdf';
import type { Payment, PaymentMethod } from '../../types';

const payment: Payment = {
  id: 'payment-id', receiptNo: 'RCPT-2026-123456', riderId: 'R01', riderName: 'Nabam Tada',
  vehicleId: null, amount: 10000, method: 'CASH', reference: null, at: '2026-12-14T20:00:00Z',
  by: null, owedBefore: null, owedAfter: null, reversesId: null, reason: null, reversed: false, receiptIssuedAt: null,
};

const ctx = {
  font: '', fillStyle: '', strokeStyle: '', lineWidth: 0, lineCap: '', lineJoin: '',
  measureText: vi.fn((value: string) => ({ width: Array.from(value).length * (Number.parseFloat(ctx.font.replace('bold ', '')) || 12) * 0.6 })),
  scale: vi.fn(), fillRect: vi.fn(), beginPath: vi.fn(), roundRect: vi.fn(), fill: vi.fn(), stroke: vi.fn(),
  moveTo: vi.fn(), lineTo: vi.fn(), closePath: vi.fn(), fillText: vi.fn<(value: string, x: number, y: number) => void>(),
};

const blobText = (blob: Blob) => new Promise<string>((resolve, reject) => {
  const reader = new FileReader();
  reader.onload = () => resolve(String(reader.result));
  reader.onerror = () => reject(reader.error);
  reader.readAsText(blob);
});
const searchable = (pdf: string) => [...pdf.matchAll(/\/ActualText <FEFF([\da-f]+)>/g)].map(([, hex]) =>
  (hex.match(/.{4}/g) ?? []).map(unit => String.fromCharCode(Number.parseInt(unit, 16))).join('')).join('\n');

beforeEach(() => {
  vi.clearAllMocks();
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue(ctx as unknown as CanvasRenderingContext2D);
  vi.spyOn(HTMLCanvasElement.prototype, 'toDataURL').mockReturnValue('data:image/jpeg;base64,/9j/2Q==');
});

describe('approved downloadable receipt design', () => {
  it.each<[PaymentMethod, string]>([['CASH', 'Paid in cash'], ['UPI', 'Paid via UPI'], ['BANK_TRANSFER', 'Paid by bank transfer']])(
    'renders %s with the correct amount, date and searchable details', async (method, subtitle) => {
      const blob = demoReceiptPdf({ ...payment, method }, payment.receiptNo!);
      const pdf = await blobText(blob);
      expect(blob.type).toBe('application/pdf');
      expect(searchable(pdf)).toContain('Payment successful\n₹100\n' + subtitle);
      expect(searchable(pdf)).toContain('Payment date: 15 Dec 2026');
      expect(searchable(pdf)).toContain('Rider: Nabam Tada');
      expect(searchable(pdf)).not.toContain('Reference:');
      expect(pdf).toContain('/MediaBox [0 0 400 550]');
      expect(pdf).not.toContain('@');
      const offsets = pdf.slice(pdf.indexOf('\nxref\n') + 1).split('\n');
      for (let id = 1; id <= 5; id++) {
        expect(pdf.slice(Number(offsets[id + 2].slice(0, 10)))).toMatch(new RegExp(`^${id} 0 obj`));
      }
      expect(Number(pdf.split('startxref\n')[1].split('\n')[0])).toBe(pdf.indexOf('\nxref\n') + 1);
      expect(ctx.roundRect).toHaveBeenCalled();
      expect(ctx.fillText).toHaveBeenCalledWith('Payment successful', expect.any(Number), expect.any(Number));
    });

  it('wraps long Unicode details and extends the page while retaining every character', async () => {
    const riderName = 'ವಿಜಯ संजय '.repeat(15).trim();
    const reference = 'BANK<&>\\-'.repeat(11);
    const pdf = await blobText(demoReceiptPdf({ ...payment, riderName, reference }, payment.receiptNo!));
    const text = searchable(pdf);
    expect(text).toContain(riderName);
    expect(text).toContain(reference);
    expect(text).toContain('Payment received');
    expect(Number(/\/MediaBox \[0 0 400 (\d+)\]/.exec(pdf)?.[1])).toBeGreaterThan(550);
    expect(ctx.fillText.mock.calls.every(([, x]) => Number(x) >= 0)).toBe(true);
  });

  it('reports a canvas failure instead of downloading an empty receipt', () => {
    vi.mocked(HTMLCanvasElement.prototype.getContext).mockReturnValue(null);
    expect(() => demoReceiptPdf(payment, payment.receiptNo!)).toThrow('Could not create the receipt');
  });
});
