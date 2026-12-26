import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import useMediaQuery from '@mui/material/useMediaQuery';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { expect, it, vi } from 'vitest';
import { SessionContext, type SessionValue } from '../../app/sessionContext';
import { getRiderAccount } from '../../lib/api/payments';
import type { AccountLine, RiderAccount as Account } from '../../types';
import { RiderAccount } from './RiderAccount';

vi.mock('../../lib/api/payments', () => ({ getRiderAccount: vi.fn(), reversePayment: vi.fn() }));
vi.mock('@mui/material/useMediaQuery', () => ({ default: vi.fn(() => false) }));

it.each([false, true])('shows deposit activity alongside payments with receipt and reversal actions (phone: %s)', async (phone) => {
  vi.mocked(useMediaQuery).mockReturnValue(phone);
  const depositLine: AccountLine = {
    kind: 'DEPOSIT_TOP_UP', date: '2026-11-23', at: '2026-11-23T10:00:00Z', amount: 50_000,
    balance: 0, to: null, days: 0, locked: false, note: 'Paid for deposit top-up',
    paymentId: null, receiptNo: null, method: null, reference: null, by: null,
    reason: null, reversed: false, canReverse: false, reverseBlock: null,
    needsDetailedReason: false, receiptIssuedAt: null,
  };
  const account: Account = {
    riderId: 'R01', riderName: 'Test Rider', phone: '9886001122', vehicleId: 'BIKE01',
    active: true, planAmount: 175_000, perDayAmount: 25_000, depositHeld: 300_000, depositShort: 0,
    usualMethod: 'UPI', owes: 0, daysLate: 0, lateSince: null, stage: null,
    rentFrom: '2026-11-01', rent: 100_000, charges: 0, paid: 100_000,
    lines: [{ ...depositLine, kind: 'DEPOSIT_REFUND', at: '2026-11-23T11:00:00Z', note: 'Deposit refunded' },
      depositLine, { ...depositLine, kind: 'DEPOSIT', amount: 85_000,
      at: '2026-11-23T09:00:00Z', note: 'Service cost deducted from deposit' }, { kind: 'PAYMENT', date: '2026-11-22', at: '2026-11-22T10:00:00Z',
      amount: -100_000, balance: 0, to: null, days: 0, locked: true, note: null,
      paymentId: 'p1', receiptNo: 'RCPT-001', method: 'UPI', reference: null, by: 'Admin',
      reason: null, reversed: false, canReverse: true, reverseBlock: null,
      needsDetailedReason: false, receiptIssuedAt: null }],
  };
  vi.mocked(getRiderAccount).mockResolvedValue(account);
  const session: SessionValue = {
    user: { name: 'Admin', email: 'admin@example.com', roleKey: 'FLEET_ADMIN' },
    tenant: 'Test', signedIn: true, restoring: false,
    signIn: vi.fn(), signOut: vi.fn(),
  };
  render(
    <QueryClientProvider client={new QueryClient()}>
      <SessionContext.Provider value={session}>
        <MemoryRouter initialEntries={['/payments/riders/R01']}>
          <Routes><Route path="/payments/riders/:riderId" element={<RiderAccount />} /></Routes>
        </MemoryRouter>
      </SessionContext.Provider>
    </QueryClientProvider>,
  );
  expect(await screen.findByText('Payment · UPI')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Reverse' })).toBeInTheDocument();
  if (phone) {
    const preview = screen.getByRole('button', { name: 'Preview receipt RCPT-001' });
    const download = screen.getByRole('button', { name: 'Download receipt RCPT-001 as PDF' });
    expect(within(preview).getByTestId('VisibilityOutlinedIcon')).toBeInTheDocument();
    expect(within(download).getByTestId('FileDownloadOutlinedIcon')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Receipt details RCPT-001' })).toBeInTheDocument();
    expect(screen.getByText(/Paid for deposit top-up/)).toBeInTheDocument();
    return;
  }
  const topUp = screen.getByRole('row', { name: /Paid for deposit top-up/ });
  const deduction = screen.getByRole('row', { name: /Service cost deducted from deposit/ });
  const refund = screen.getByRole('row', { name: /Deposit refunded/ });
  expect(within(refund).getByText('₹500')).toBeInTheDocument();
  expect(within(refund).queryByRole('button')).not.toBeInTheDocument();
  expect(within(topUp).getByText('₹500')).toBeInTheDocument();
  expect(within(deduction).getByText(/₹850/)).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Receipt' })).toBeInTheDocument();
});
