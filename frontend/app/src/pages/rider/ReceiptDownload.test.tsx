import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, within } from '@testing-library/react';
import useMediaQuery from '@mui/material/useMediaQuery';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { renderReceiptPdf } from '../../components/renderReceiptPdf';
import { downloadRiderReceipt, type RiderWorkspaceData } from '../../lib/api/riderWorkspace';
import { ReceiptDownload } from './ReceiptDownload';

vi.mock('../../lib/api/riderWorkspace', () => ({ downloadRiderReceipt: vi.fn() }));
vi.mock('../../components/renderReceiptPdf', () => ({ renderReceiptPdf: vi.fn() }));
vi.mock('@mui/material/useMediaQuery', () => ({ default: vi.fn(() => false) }));
type Row = RiderWorkspaceData['payments'][number];
const paid: Row = { paymentId: 'id', receipt: 'RCPT-2026-000125', amount: 75000, date: '2026-12-09',
  kind: 'PAYMENT', reversed: false };

function show(row: Row, compact = false) {
  return render(<QueryClientProvider client={new QueryClient()}><ReceiptDownload payment={row} compact={compact} /></QueryClientProvider>);
}

describe('rider receipt actions', () => {
  beforeEach(() => { vi.resetAllMocks(); vi.mocked(useMediaQuery).mockReturnValue(false); });
  it.each([
    [{ ...paid, receipt: null }, 'Receipt unavailable'],
    [{ ...paid, paymentId: undefined }, 'Receipt unavailable'],
    [{ ...paid, kind: 'REVERSAL' }, 'Payment reversed'],
    [{ ...paid, reversed: true }, 'Payment reversed'],
  ] as const)('explains unavailable receipts', (row, reason) => {
    show(row);
    expect(screen.getByText(reason)).toBeVisible();
    expect(screen.queryByRole('button')).toBeNull();
  });

  it.each([false, true])('previews the PDF beside Download and retries a failed preview (phone: %s)', async (phone) => {
    vi.mocked(useMediaQuery).mockReturnValue(phone);
    const pdf = new Blob(['%PDF-1.4'], { type: 'application/pdf' });
    vi.mocked(downloadRiderReceipt).mockRejectedValueOnce(new Error('Offline')).mockResolvedValueOnce(pdf);
    vi.mocked(renderReceiptPdf).mockImplementation(async (_pdf, target) => {
      const page = document.createElement('canvas');
      page.setAttribute('role', 'img');
      page.setAttribute('aria-label', 'Receipt page 1');
      target.append(page);
    });
    show(paid, phone);
    const preview = screen.getByRole('button', { name: 'Preview receipt RCPT-2026-000125' });
    expect(preview.nextElementSibling).toBe(screen.getByRole('button', { name: 'Download receipt RCPT-2026-000125 as PDF' }));
    if (phone) expect(within(preview).getByTestId('VisibilityOutlinedIcon')).toBeInTheDocument();
    fireEvent.click(preview);
    const dialog = within(await screen.findByRole('dialog', { name: /Receipt preview/ }));
    expect(await dialog.findByRole('alert')).toHaveTextContent('Offline');
    fireEvent.click(dialog.getByRole('button', { name: 'Retry' }));
    expect(await dialog.findByRole('img', { name: 'Receipt page 1' })).toBeVisible();
    expect(renderReceiptPdf).toHaveBeenCalledWith(pdf, expect.any(HTMLDivElement), expect.any(AbortSignal));
    expect(downloadRiderReceipt).toHaveBeenNthCalledWith(1, 'id');
    expect(downloadRiderReceipt).toHaveBeenNthCalledWith(2, 'id');
  });

  it('reports a failed download inline and retries the same payment', async () => {
    vi.mocked(downloadRiderReceipt).mockRejectedValueOnce(new Error('Offline')).mockRejectedValueOnce(new Error('Still offline'));
    show(paid);
    const button = screen.getByRole('button', { name: 'Download receipt RCPT-2026-000125 as PDF' });
    fireEvent.click(button);
    expect(await screen.findByRole('alert')).toHaveTextContent('Offline');
    fireEvent.click(button);
    expect(await screen.findByText(/Still offline/)).toBeVisible();
    expect(vi.mocked(downloadRiderReceipt).mock.calls.map(([id]) => id)).toEqual(['id', 'id']);
  });
});
