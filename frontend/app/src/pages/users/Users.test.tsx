import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { SessionContext, type SessionValue } from '../../app/sessionContext';
import { listUsers } from '../../lib/api/users';
import type { User, UserRole } from '../../types';
import { Users } from './Users';

vi.mock('../../lib/api/users', () => ({ listUsers: vi.fn(), updateUser: vi.fn() }));

function show(roleKey: UserRole) {
  const session: SessionValue = {
    user: { name: 'Admin', email: 'admin@example.com', roleKey },
    tenant: 'Test Tenant', personas: [], signedIn: true, restoring: false,
    signIn: vi.fn(), signOut: vi.fn(), switchPersona: vi.fn(),
  };
  const accounts: User[] = [
    { id: 'super', name: 'Platform Admin', email: 'super@example.com', role: 'SUPER_ADMIN',
      status: 'ACTIVE', lastActiveAt: null, createdOn: '2026-01-01T00:00:00Z' },
    { id: 'fleet', name: 'Fleet Owner', email: 'fleet@example.com', role: 'FLEET_ADMIN',
      status: 'ACTIVE', lastActiveAt: null, createdOn: '2026-01-01T00:00:00Z' },
  ];
  vi.mocked(listUsers).mockResolvedValue({ content: accounts, page: 0, size: 12, totalElements: 2, totalPages: 1 });
  render(
    <QueryClientProvider client={new QueryClient()}>
      <SessionContext.Provider value={session}>
        <MemoryRouter><Users /></MemoryRouter>
      </SessionContext.Provider>
    </QueryClientProvider>,
  );
}

describe('Users role visibility', () => {
  it.each(['FLEET_ADMIN', 'FLEET_STAFF', 'SERVICE_MANAGER'] as const)('shows super admins with Edit disabled for %s', async (role) => {
    show(role);
    expect(await screen.findByText('Fleet Owner')).toBeInTheDocument();
    const superAdminRow = screen.getByText('Platform Admin').closest('tr')!;
    const fleetAdminRow = screen.getByText('Fleet Owner').closest('tr')!;
    expect(within(superAdminRow).getByRole('button', { name: 'Edit' })).toBeDisabled();
    expect(within(fleetAdminRow).getByRole('button', { name: 'Edit' })).toBeEnabled();
    expect(listUsers).toHaveBeenLastCalledWith(0, 12);
  });

  it('keeps the super admin role and accounts visible to super admins', async () => {
    show('SUPER_ADMIN');
    expect(await screen.findByText('Platform Admin')).toBeInTheDocument();
    expect(screen.getAllByText('Super admin')).toHaveLength(2);
    const superAdminRow = screen.getByText('Platform Admin').closest('tr')!;
    expect(within(superAdminRow).getByRole('button', { name: 'Edit' })).toBeEnabled();
    expect(listUsers).toHaveBeenLastCalledWith(0, 12);
  });
});
