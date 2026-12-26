import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ToastProvider } from '../../../app/ToastProvider';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { recordDepositTopUp } from '../../../lib/api/riders';
import type { RiderDetail } from '../../../types';
import { RiderDeposit } from './RiderDeposit';

vi.mock('../../../lib/api/riders', () => ({
  recordDepositTopUp: vi.fn().mockResolvedValue(undefined),
}));

const rider: RiderDetail = {
  id: 'R01', name: 'Test Rider', phone: '9876543210', status: 'INACTIVE', kycStatus: 'PENDING',
  planAmount: 175000, depositHeld: 300000, billingDay: 'MONDAY', currentVehicleId: null,
  onboardedOn: '2026-09-26', paymentStatus: 'PENDING', duesPaise: 0, assignments: [],
  platform: 'Zomato', paymentDay: 'MONDAY', paymentMode: 'UPI',
};

function show(deposit: Partial<RiderDetail>, canManage = true) {
  const client = new QueryClient();
  const router = createMemoryRouter([{ path: '/', element: <RiderDeposit rider={{ ...rider, ...deposit }} canManage={canManage} /> }]);
  render(<ToastProvider><QueryClientProvider client={client}><RouterProvider router={router} /></QueryClientProvider></ToastProvider>);
}

describe('rider deposit', () => {
  it('shows the plan and actual balance and records a top-up in paise', async () => {
    show({ depositPlan: 300000, availableDepositBalance: 100000 });
    expect(screen.getByText('₹3,000')).toBeInTheDocument();
    expect(screen.getByText('₹1,000')).toBeInTheDocument();

    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Record top-up' }));
    await user.type(screen.getByRole('textbox', { name: /Top-up received/ }), '500');
    await user.click(screen.getByRole('button', { name: 'Record top-up' }));
    expect(recordDepositTopUp).toHaveBeenCalledWith('R01', 50000, expect.any(String));
    const toast = await screen.findByRole('status');
    expect(toast).toHaveTextContent('Deposit top-up recorded · ₹500');
    expect(toast.closest('.MuiSnackbar-root')).toHaveClass('MuiSnackbar-anchorOriginTopCenter');
  });

  it('keeps the panel read-only when no deposit balance has been recorded', () => {
    show({ depositPlan: 300000, availableDepositBalance: null });
    expect(screen.getByText('₹3,000')).toBeInTheDocument();
    expect(screen.getByText('Not recorded')).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('shows a fully paid deposit without a second step', () => {
    show({ depositPlan: 300000, availableDepositBalance: 300000 });
    expect(screen.getAllByText('₹3,000')).toHaveLength(2);
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });
});
