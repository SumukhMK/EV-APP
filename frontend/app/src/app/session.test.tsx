import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import { DEMO_ACCOUNTS, DEMO_MOBILITY } from './demoAccounts';
import { SessionProvider } from './session';
import { useSession } from './sessionContext';

describe('demo account sign-in', () => {
  beforeEach(() => sessionStorage.clear());

  it.each(DEMO_ACCOUNTS)('restores $roleKey until sign-out', async ({ email, roleKey }) => {
    const session = renderHook(useSession, { wrapper: SessionProvider });
    expect(session.result.current.signedIn).toBe(false);
    await act(() => session.result.current.signIn(email, 'demo-build', roleKey === 'RIDER'
      ? { accountType: 'RIDER' } : { accountType: 'STAFF', mobilityId: DEMO_MOBILITY.id }));
    expect(session.result.current.user.roleKey).toBe(roleKey);
    session.unmount();

    const restored = renderHook(useSession, { wrapper: SessionProvider });
    expect(restored.result.current.signedIn).toBe(true);
    expect(restored.result.current.user.email).toBe(email);
    act(() => restored.result.current.signOut());
    expect(restored.result.current.signedIn).toBe(false);
  });

  it('rejects staff credentials for a different mobility or the Rider tab', async () => {
    const { result } = renderHook(useSession, { wrapper: SessionProvider });
    const staff = DEMO_ACCOUNTS.find((account) => account.roleKey === 'FLEET_ADMIN')!;
    await expect(result.current.signIn(staff.email, 'demo-build', { accountType: 'STAFF', mobilityId: 'other' })).rejects.toThrow();
    await expect(result.current.signIn(staff.email, 'demo-build', { accountType: 'RIDER' })).rejects.toThrow();
    expect(result.current.signedIn).toBe(false);
  });

  it('rejects a rider using a staff role or a wrong password', async () => {
    const { result } = renderHook(useSession, { wrapper: SessionProvider });
    await expect(result.current.signIn('rider@g1mobility.in', 'demo-build', { accountType: 'STAFF', mobilityId: DEMO_MOBILITY.id })).rejects.toThrow();
    await expect(result.current.signIn('rider@g1mobility.in', 'wrong', { accountType: 'RIDER' })).rejects.toThrow();
    expect(result.current.signedIn).toBe(false);
  });
});
