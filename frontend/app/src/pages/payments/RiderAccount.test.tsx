import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { expect, it, vi } from 'vitest';
import { SessionContext, type SessionValue } from '../../app/sessionContext';
import { getRiderAccount } from '../../lib/api/payments';
import type { RiderAccount as Account } from '../../types';
import { RiderAccount } from './RiderAccount';

vi.mock('../../lib/api/payments', () => ({ getRiderAccount: vi.fn(), reversePayment: vi.fn() }));

it('keeps payment history and reversal available without a receipt action', async () => {
  const account: Account = {
    riderId: 'R01', riderName: 'Test Rider', phone: '9886001122', vehicleId: 'BIKE01',
    active: true, planAmount: 175_000, perDayAmount: 25_000, depositHeld: 300_000, depositShort: 0,
    usualMethod: 'UPI', owes: 0, daysLate: 0, lateSince: null, stage: null,
    rentFrom: '2026-11-01', rent: 100_000, charges: 0, paid: 100_000,
    lines: [{ kind: 'PAYMENT', date: '2026-11-22', at: '2026-11-22T10:00:00Z',
      amount: -100_000, balance: 0, to: null, days: 0, locked: true, note: null,
      paymentId: 'p1', receiptNo: 'RCPT-001', method: 'UPI', reference: null, by: 'Admin',
      reason: null, reversed: false, canReverse: true, reverseBlock: null,
      needsDetailedReason: false, receiptIssuedAt: null }],
  };
  vi.mocked(getRiderAccount).mockResolvedValue(account);
  const session: SessionValue = {
    user: { name: 'Admin', email: 'admin@example.com', roleKey: 'FLEET_ADMIN' },
    tenant: 'Test', personas: [], signedIn: true, restoring: false,
    signIn: vi.fn(), signOut: vi.fn(), switchPersona: vi.fn(),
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
  expect(screen.queryByRole('button', { name: /receipt/i })).not.toBeInTheDocument();
});
