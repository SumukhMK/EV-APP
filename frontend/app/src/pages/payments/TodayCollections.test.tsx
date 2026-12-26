import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { downloadReceiptPdf, getPayment, getPaymentsReceived, markReceiptIssued } from '../../lib/api/payments';
import { isoDay, thisWeek } from '../../lib/dateRange';
import type { TodayCollections as Received } from '../../types';
import { TodayCollections } from './TodayCollections';
import useMediaQuery from '@mui/material/useMediaQuery';

vi.mock('@mui/material/useMediaQuery', () => ({ default: vi.fn(() => false) }));
vi.mock('../../components/renderReceiptPdf', () => ({ renderReceiptPdf: vi.fn().mockResolvedValue(undefined) }));

vi.mock('../../lib/api/payments', () => ({
  getPaymentsReceived: vi.fn(),
  getPayment: vi.fn(),
  downloadReceiptPdf: vi.fn(),
  markReceiptIssued: vi.fn(),
}));
const received = vi.mocked(getPaymentsReceived);

function empty(from: string, to: string): Received {
  return { date: to, from, to, total: 0, count: 0, byStaff: [], payments: [] };
}

function show(path = '/payments/today') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <TodayCollections />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const today = isoDay(new Date());
const week = thisWeek(today);

beforeEach(() => {
  vi.mocked(useMediaQuery).mockReturnValue(false);
  received.mockReset();
  received.mockImplementation(async (from, to) => empty(from, to));
});

describe('Payments received', () => {
  it.each([false, true])('paginates payments and resets the page when dates change (mobile: %s)', async (mobile) => {
    vi.mocked(useMediaQuery).mockReturnValue(mobile);
    received.mockImplementation(async (from, to) => ({
      ...empty(from, to), count: 26, total: 260_000,
      payments: Array.from({ length: 26 }, (_, i) => ({
        id: `p${i}`, receiptNo: `RCPT-${i}`, riderId: `R${i}`, riderName: `Test rider ${i}`,
        vehicleId: null, amount: 10_000, method: 'CASH' as const, reference: null,
        at: '2026-11-03T06:30:00Z', by: 'Admin', owedBefore: 20_000, owedAfter: 10_000,
        reversesId: null, reason: null, reversed: false, receiptIssuedAt: null,
      })),
    }));
    // Start on an explicit multi-day range: on Mondays, "This week" and
    // "Today" are identical and clicking Today must not reset pagination.
    show('/payments/today?from=2026-11-01&to=2026-11-07');
    const user = userEvent.setup();
    await screen.findByText('Test rider 0');
    expect(received).toHaveBeenCalledWith('2026-11-01', '2026-11-07');
    expect(screen.queryByText('Test rider 25')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Previous' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Next' }));
    expect(screen.getByText('Test rider 25')).toBeInTheDocument();
    expect(screen.queryByText('Test rider 0')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
    received.mockClear();
    await user.click(screen.getByRole('button', { name: 'Today' }));
    await waitFor(() => expect(received).toHaveBeenLastCalledWith(today, today));
    expect(await screen.findByText('Test rider 0')).toBeInTheDocument();
    expect(screen.queryByText('Test rider 25')).not.toBeInTheDocument();
  });

  it('opens on this week and asks the server for exactly that range', async () => {
    show();
    await waitFor(() => expect(received).toHaveBeenCalledWith(week.from, week.to));
    expect(screen.getByRole('button', { name: 'This week' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Reset to this week' })).not.toBeInTheDocument();
  });

  it('shows totals and every payment in a picked range', async () => {
    received.mockResolvedValue({
      ...empty('2026-11-01', '2026-11-07'),
      total: 150_000,
      count: 1,
      byStaff: [{ name: 'Meenakshi Iyer', count: 1, cash: 150_000, upi: 0, bank: 0, total: 150_000 }],
      payments: [{
        id: 'p1', receiptNo: 'RCPT-2026-000001', riderId: 'R07', riderName: 'Harish Babu', vehicleId: null,
        amount: 150_000, method: 'CASH', reference: null, at: '2026-11-03T06:30:00Z', by: 'Meenakshi Iyer',
        owedBefore: 200_000, owedAfter: 50_000, reversesId: null, reason: null, reversed: false,
        receiptIssuedAt: null,
      }],
    });
    show('/payments/today?from=2026-11-01&to=2026-11-07');
    expect(await screen.findByText('Harish Babu')).toBeInTheDocument();
    expect(received).toHaveBeenCalledWith('2026-11-01', '2026-11-07');
    expect(screen.getAllByText('₹1,500').length).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: 'Reset to this week' })).toBeInTheDocument();
  });

  it('offers phone receipt icons outside the rider link and keeps receipt details available', async () => {
    vi.mocked(useMediaQuery).mockReturnValue(true);
    const payment: Received['payments'][number] = {
      id: 'p1', receiptNo: 'RCPT-2026-000001', riderId: 'R07', riderName: 'Harish Babu', vehicleId: null,
      amount: 150_000, method: 'CASH', reference: null, at: '2026-11-03T06:30:00Z', by: 'Admin',
      owedBefore: 200_000, owedAfter: 50_000, reversesId: null, reason: null, reversed: false, receiptIssuedAt: null,
    };
    received.mockResolvedValue({ ...empty(week.from, week.to), count: 1, total: payment.amount, payments: [payment] });
    vi.mocked(getPayment).mockResolvedValue(payment);
    vi.mocked(downloadReceiptPdf).mockResolvedValue(new Blob(['%PDF-1.4'], { type: 'application/pdf' }));
    show();

    const riderLink = await screen.findByRole('link', { name: /Harish Babu/ });
    expect(riderLink).toHaveAttribute('href', '/payments/riders/R07');
    const preview = screen.getByRole('button', { name: 'Preview receipt RCPT-2026-000001' });
    const download = screen.getByRole('button', { name: 'Download receipt RCPT-2026-000001 as PDF' });
    expect(within(preview).getByTestId('VisibilityOutlinedIcon')).toBeInTheDocument();
    expect(within(download).getByTestId('FileDownloadOutlinedIcon')).toBeInTheDocument();
    expect(preview).not.toHaveTextContent(/Preview/);
    expect(download).not.toHaveTextContent(/Download/);
    expect(riderLink).not.toContainElement(preview);
    expect(riderLink).not.toContainElement(download);

    fireEvent.click(preview);
    const previewDialog = await screen.findByRole('dialog', { name: /Receipt preview/ });
    await waitFor(() => expect(downloadReceiptPdf).toHaveBeenCalledWith(payment.id));
    expect(markReceiptIssued).not.toHaveBeenCalled();
    fireEvent.click(within(previewDialog).getByRole('button', { name: 'Close' }));
    await waitFor(() => expect(screen.queryByRole('dialog', { name: /Receipt preview/ })).not.toBeInTheDocument());

    fireEvent.click(screen.getByRole('button', { name: 'Receipt details RCPT-2026-000001' }));
    await waitFor(() => expect(getPayment).toHaveBeenCalledWith(payment.id));
    expect(await screen.findByRole('button', { name: 'Print' })).toBeVisible();
  });

  it('says so when a range has no payments', async () => {
    show('/payments/today?from=2025-01-01&to=2025-01-07');
    expect((await screen.findAllByText(/No payments between/)).length).toBeGreaterThan(0);
  });

  it('an end date before the start shows an error and asks the server nothing', async () => {
    show('/payments/today?from=2026-11-10&to=2026-11-05');
    expect((await screen.findAllByText('The end date cannot be before the start date.')).length).toBeGreaterThan(0);
    expect(screen.getByLabelText('End date')).toHaveAttribute('aria-invalid', 'true');
    expect(received).not.toHaveBeenCalled();
  });

  it('picking dates in the calendars refetches, and Reset brings back this week', async () => {
    show();
    const user = userEvent.setup();
    await waitFor(() => expect(received).toHaveBeenCalled());
    fireEvent.change(screen.getByLabelText('Start date'), { target: { value: '2026-10-01' } });
    fireEvent.change(screen.getByLabelText('End date'), { target: { value: '2026-10-31' } });
    await waitFor(() => expect(received).toHaveBeenLastCalledWith('2026-10-01', '2026-10-31'));

    await user.click(screen.getByRole('button', { name: 'Reset to this week' }));
    await waitFor(() => expect(received).toHaveBeenLastCalledWith(week.from, week.to));
  });

  it('Today is one tap', async () => {
    show();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Today' }));
    await waitFor(() => expect(received).toHaveBeenLastCalledWith(today, today));
  });
});
