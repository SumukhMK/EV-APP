import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { SessionContext, type SessionValue } from '../../app/sessionContext';
import { decideKyc, getRider } from '../../lib/api/riders';
import { getAadhaarCopyUrl } from '../../lib/api/scans';
import { ApiError } from '../../lib/api/client';
import { getRiderAccount } from '../../lib/api/payments';
import type { RiderDetail as RiderDetailRecord } from '../../types';
import { RiderDetail } from './RiderDetail';

vi.mock('../../lib/api/riders', () => ({
  getRider: vi.fn(),
  decideKyc: vi.fn(),
}));
vi.mock('../../lib/api/payments', () => ({ getRiderAccount: vi.fn() }));
vi.mock('../../lib/api/scans', () => ({ getAadhaarCopyUrl: vi.fn() }));
vi.mock('../../lib/api/vehicles', () => ({
  getVehicle: vi.fn(),
}));

const rider = vi.mocked(getRider);
const kyc = vi.mocked(decideKyc);
const payments = vi.mocked(getRiderAccount);

const pending: RiderDetailRecord = {
  id: 'R11',
  name: 'QA Rider One',
  phone: '9876500001',
  status: 'ACTIVE',
  kycStatus: 'PENDING',
  planAmount: 175000,
  depositHeld: 300000,
  billingDay: 'MONDAY',
  currentVehicleId: null,
  onboardedOn: '2026-10-04',
  paymentStatus: 'PENDING',
  platform: 'Zomato',
  paymentDay: 'MONDAY',
  paymentMode: 'UPI',
  assignments: [],
} as unknown as RiderDetailRecord;

const session = {
  user: { name: 'Meenakshi Iyer', roleKey: 'FLEET_ADMIN', email: 'meenakshi@g1mobility.in' },
  tenant: 'G1 Mobility',
  personas: [],
  signedIn: true,
  restoring: false,
  signIn: async () => {},
  signOut: () => {},
  switchPersona: () => {},
} satisfies SessionValue;

function show(roleKey: SessionValue['user']['roleKey'] = 'FLEET_ADMIN') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <SessionContext.Provider value={{ ...session, user: { ...session.user, roleKey } }}>
        <MemoryRouter initialEntries={['/riders/R11']}>
          <Routes>
            <Route path="/riders/:riderId" element={<RiderDetail />} />
          </Routes>
        </MemoryRouter>
      </SessionContext.Provider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  rider.mockReset();
  kyc.mockReset();
  payments.mockReset();
  payments.mockResolvedValue({
    riderId: 'R01', riderName: 'x', phone: '', vehicleId: null, active: true, planAmount: 0, perDayAmount: 0, depositHeld: 0, depositShort: 0,
    usualMethod: 'UPI', owes: 0, daysLate: 0, lateSince: null, stage: null, rentFrom: null, rent: 0, charges: 0,
    paid: 0, lines: [],
  });
});

/**
 * The decision was saved and the screen kept saying "KYC pending" until a
 * reload: the mutation invalidated the list's key, not the detail's.
 */
describe('KYC decision', () => {
  it('shows the new status without a reload', async () => {
    rider
      .mockResolvedValueOnce(pending)
      .mockResolvedValue({ ...pending, kycStatus: 'VERIFIED' });
    kyc.mockResolvedValue({ ...pending, kycStatus: 'VERIFIED' });
    show();
    const user = userEvent.setup();

    expect(await screen.findByText('KYC pending')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Verify' }));

    expect(await screen.findByText('Verified')).toBeInTheDocument();
    expect(kyc).toHaveBeenCalledWith('R11', 'VERIFIED');
    expect(rider.mock.calls.length).toBeGreaterThanOrEqual(2);
  });

  it('asks before rejecting and shows the error when the save fails', async () => {
    rider.mockResolvedValue(pending);
    kyc.mockRejectedValue(new Error('KYC service is down'));
    show();
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Reject' }));
    expect(kyc).not.toHaveBeenCalled();
    await user.click(await screen.findByRole('button', { name: 'Reject KYC' }));

    expect(kyc).toHaveBeenCalledWith('R11', 'REJECTED');
    expect(await screen.findByText('KYC service is down')).toBeInTheDocument();
  });
});

/**
 * The "Bike history" panel is a timeline now: the current bike is the open
 * row on top, and every closed row below it says why the bike came back and
 * who closed it. The current-bike panel above also prints the bike id, so
 * these queries stay inside the list.
 *
 * The panel starts collapsed — the page is long enough without two full
 * tables — so each test opens it first, the way a person would.
 */
describe('Bike history timeline', () => {
  const withHistory: RiderDetailRecord = {
    ...pending,
    currentVehicleId: 'BLRSS0428',
    assignments: [
      { vehicleId: 'BLRSS0428', startedOn: '2026-04-08', endedOn: null, days: 181, reason: null, returnCondition: null, closedBy: null },
      { vehicleId: 'FBLSS0112', startedOn: '2025-12-02', endedOn: '2026-03-27', days: 115, reason: 'BREAKDOWN', returnCondition: 'NONE', closedBy: 'Meenakshi Iyer' },
    ],
  } as unknown as RiderDetailRecord;

  it('starts collapsed and expands on clicking the title', async () => {
    rider.mockResolvedValue(withHistory);
    show();
    const user = userEvent.setup();

    const toggle = await screen.findByRole('button', { name: /Bike history/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByRole('list', { name: 'Bikes this rider has held' })).not.toBeInTheDocument();

    await user.click(toggle);
    expect(await screen.findByRole('list', { name: 'Bikes this rider has held' })).toBeInTheDocument();
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
  });

  it('renders the bikes newest first, the open one marked', async () => {
    rider.mockResolvedValue(withHistory);
    show();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: /Bike history/ }));

    const list = await screen.findByRole('list', { name: 'Bikes this rider has held' });
    const items = within(list).getAllByRole('listitem');
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent('BLRSS0428');
    expect(items[0]).toHaveTextContent('On this bike now');
    expect(items[1]).toHaveTextContent('FBLSS0112');
    expect(items[1]).toHaveTextContent('Breakdown');
    expect(items[1]).toHaveTextContent('Meenakshi Iyer');
  });

  it('keeps the empty state for a rider who never held a bike', async () => {
    rider.mockResolvedValue(pending);
    show();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: /Bike history/ }));

    expect(await screen.findByText('This rider has never held a bike.')).toBeInTheDocument();
    expect(screen.queryByRole('list', { name: 'Bikes this rider has held' })).not.toBeInTheDocument();
  });
});

describe('Payment history panel', () => {
  it('starts collapsed and expands to show the empty state', async () => {
    rider.mockResolvedValue(pending);
    show();
    const user = userEvent.setup();

    const toggle = await screen.findByRole('button', { name: /Payment history/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByText('No open plan. Rent is billed for as long as a bike is assigned.')).not.toBeInTheDocument();

    await user.click(toggle);
    expect(
      await screen.findByText('No open plan. Rent is billed for as long as a bike is assigned.'),
    ).toBeInTheDocument();
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
  });
});

describe('Aadhaar copy', () => {
  it('is offered to admins, opens the link in a new tab, and says when none is kept', async () => {
    rider.mockResolvedValue(pending);
    const copy = vi.mocked(getAadhaarCopyUrl);
    const tab = { opener: 'x', location: { href: '' }, close: vi.fn() };
    const open = vi.spyOn(window, 'open').mockReturnValue(tab as unknown as Window);
    copy.mockResolvedValueOnce({ url: 'https://files.example/copy', expiresInSeconds: 300 });
    show();
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'View Aadhaar copy' }));
    await vi.waitFor(() => expect(tab.location.href).toBe('https://files.example/copy'));
    expect(copy).toHaveBeenCalledWith('R11');
    expect(open).toHaveBeenCalledWith('', '_blank');
    expect(tab.opener).toBeNull();

    copy.mockRejectedValueOnce(new ApiError('Not found', 404));
    await user.click(screen.getByRole('button', { name: 'View Aadhaar copy' }));
    expect(await screen.findByText('No copy is kept for this rider.')).toBeInTheDocument();
    expect(tab.close).toHaveBeenCalled();
    open.mockRestore();
  });

  it('is not offered to staff', async () => {
    rider.mockResolvedValue(pending);
    show('FLEET_STAFF');
    await screen.findByText('QA Rider One');
    expect(screen.queryByRole('button', { name: 'View Aadhaar copy' })).not.toBeInTheDocument();
  });
});
