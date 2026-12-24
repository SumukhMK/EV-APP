import { afterEach, describe, expect, it, vi } from 'vitest';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { Login } from './Login';
import { SessionContext, type SessionValue } from '../app/sessionContext';
import { ApiError } from '../lib/api/client';

vi.mock('../lib/api/auth', () => ({
  resolveStaffMobility: vi.fn(async (email: string, password: string) => {
    if (email === 'meenakshi@g1mobility.in' && password === 'staff-pass') return { id: 'g1', name: 'G1 Mobility Rentals' };
    throw new ApiError('Invalid account type, email or password', 401);
  }),
  fleetByDomain: vi.fn(async (domain: string) => {
    if (domain === 'g1mobility.in') return { id: 'g1', name: 'G1 Mobility Rentals' };
    return null;
  }),
  listMobilities: vi.fn(async () => ({
    content: [
      { id: 'g1', name: 'G1 Mobility Rentals' },
      { id: 'g2', name: 'Volt Rides' },
    ],
    last: true,
  })),
}));

function renderLogin(signIn: SessionValue['signIn']) {
  const session: SessionValue = {
    user: { name: 'Meenakshi Iyer', roleKey: 'FLEET_ADMIN', email: 'meenakshi@g1mobility.in' },
    tenant: 'G1 Mobility Rentals',
    signedIn: false,
    restoring: false,
    signIn,
    signOut: vi.fn(),
  };
  return render(
    <QueryClientProvider client={new QueryClient()}><MemoryRouter>
      <SessionContext.Provider value={session}>
        <Login />
      </SessionContext.Provider>
    </MemoryRouter></QueryClientProvider>,
  );
}

describe('Login', () => {
  it('starts with empty credentials and clears both fields when the role changes', async () => {
    renderLogin(vi.fn());
    const email = screen.getByLabelText(/email/i);
    const password = screen.getByLabelText(/^Password/);
    expect(email).toHaveValue('');
    expect(password).toHaveValue('');
    await userEvent.type(email, 'admin@example.com');
    await userEvent.type(password, 'typed-password');
    await userEvent.click(screen.getByRole('tab', { name: 'Staff' }));
    expect(email).toBeEnabled();
    expect(password).toBeEnabled();
    expect(screen.getByRole('combobox', { name: /mobility/i })).toBeEnabled();
    expect(email).toHaveValue('');
    expect(password).toHaveValue('');
  });

  it('lists active fleets before email entry and keeps the selection while typing', async () => {
    renderLogin(vi.fn());
    await userEvent.click(screen.getByRole('tab', { name: 'Staff' }));
    const picker = screen.getByRole('combobox', { name: /mobility/i });
    await userEvent.click(picker);
    await userEvent.click(await screen.findByRole('option', { name: 'G1 Mobility Rentals' }));
    await userEvent.type(screen.getByLabelText(/email/i), 'staff@other.example');
    expect(picker).toHaveTextContent('G1 Mobility Rentals');
  });

  it('selects only the verified staff mobility and waits for Sign in', async () => {
    const signIn = vi.fn().mockResolvedValue(undefined);
    renderLogin(signIn);
    await userEvent.click(screen.getByRole('tab', { name: 'Staff' }));
    await userEvent.type(screen.getByLabelText(/email/i), 'meenakshi@g1mobility.in');
    const picker = screen.getByRole('combobox', { name: /mobility/i });
    // The domain lookup fills the fleet in before the password is typed.
    await waitFor(() => expect(picker).toHaveTextContent('G1 Mobility Rentals'), { timeout: 3000 });
    expect(picker).toHaveAttribute('aria-disabled', 'true');
    expect(signIn).not.toHaveBeenCalled();
    await userEvent.type(screen.getByLabelText(/^Password/), 'staff-pass');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));
    expect(signIn).toHaveBeenCalledWith('meenakshi@g1mobility.in', 'staff-pass', { accountType: 'STAFF', mobilityId: 'g1' });
  });

  it('opens the picker for an unknown domain and requires a choice before signing in', async () => {
    const signIn = vi.fn().mockResolvedValue(undefined);
    renderLogin(signIn);
    await userEvent.click(screen.getByRole('tab', { name: 'Staff' }));
    await userEvent.type(screen.getByLabelText(/email/i), 'someone@other.example');
    const picker = screen.getByRole('combobox', { name: /mobility/i });
    await waitFor(() => expect(picker).toBeEnabled(), { timeout: 3000 });
    // The unknown domain leaves the picker empty, waiting for a choice.
    expect(screen.getByText(/pick your fleet/i)).toBeInTheDocument();
    // Submitting without a fleet shakes the field instead of signing in.
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));
    expect(signIn).not.toHaveBeenCalled();
    expect(screen.getByRole('button', { name: /sign in/i })).toBeEnabled();
    await waitFor(() => expect(picker).toHaveAttribute('aria-invalid', 'true'));
    await waitFor(() => expect(picker).toHaveFocus());
    await userEvent.click(picker);
    await userEvent.click(await screen.findByRole('option', { name: 'Volt Rides' }));
    await userEvent.type(screen.getByLabelText(/^Password/), 'whatever');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));
    expect(signIn).toHaveBeenCalledWith('someone@other.example', 'whatever', { accountType: 'STAFF', mobilityId: 'g2' });
  });

  it('passes what was typed to the session, not a hardcoded account', async () => {
    const signIn = vi.fn().mockResolvedValue(undefined);
    renderLogin(signIn);

    await userEvent.clear(screen.getByLabelText(/email/i));
    await userEvent.type(screen.getByLabelText(/email/i), 'dhananjay@g1mobility.in');
    await userEvent.clear(screen.getByLabelText(/^Password/));
    await userEvent.type(screen.getByLabelText(/^Password/), 'hunter2');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(signIn).toHaveBeenCalledWith('dhananjay@g1mobility.in', 'hunter2', { accountType: 'RIDER' });
  });

  it('repeats the backend message verbatim when the credentials are rejected', async () => {
    renderLogin(vi.fn().mockRejectedValue(new ApiError('Invalid email or password', 401)));
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/invalid email or password/i));
    // Rejected, not stuck: the button must be usable for a second attempt.
    expect(screen.getByRole('button', { name: /sign in/i })).toBeEnabled();
  });

  it('attaches a 422 to the field the server named', async () => {
    renderLogin(vi.fn().mockRejectedValue(new ApiError('Email is required', 422, 'email')));
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => expect(screen.getByLabelText(/email/i)).toHaveAccessibleDescription(/email is required/i));
    // A field error is not a banner error.
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('says the server broke when it answers 5xx', async () => {
    renderLogin(vi.fn().mockRejectedValue(new ApiError('Internal Server Error', 500)));
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/server hit a problem/i));
  });

  it('reports a server that is simply unreachable differently', async () => {
    renderLogin(vi.fn().mockRejectedValue(new Error('Failed to fetch')));
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/cannot reach the server/i));
  });

  it('reports a request that hung as a timeout, not a crash', async () => {
    const abort = new DOMException('The operation was aborted.', 'AbortError');
    renderLogin(vi.fn().mockRejectedValue(abort));
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/took too long/i));
  });

  it('does not fire a second sign-in while the first is in flight', async () => {
    const signIn = vi.fn().mockImplementation(() => new Promise(() => {}));
    renderLogin(signIn);

    const button = screen.getByRole('button', { name: /sign in/i });
    await userEvent.click(button);
    await waitFor(() => expect(button).toBeDisabled());
    expect(signIn).toHaveBeenCalledOnce();
  });

  /**
   * The eye shows the password for two seconds and hides it again — the
   * field must actually change type, not just swap the icon, or the reveal
   * is a lie. fireEvent keeps the timer assertions synchronous.
   */
  describe('password reveal', () => {
    afterEach(() => vi.useRealTimers());

    it('shows the password for two seconds and hides it again', () => {
      vi.useFakeTimers();
      renderLogin(vi.fn().mockResolvedValue(undefined));

      const field = screen.getByLabelText(/^Password/);
      expect(field).toHaveAttribute('type', 'password');

      fireEvent.click(screen.getByRole('button', { name: 'Show password' }));
      expect(field).toHaveAttribute('type', 'text');

      // act flushes the re-render the timer's state update queues.
      act(() => {
        vi.advanceTimersByTime(2000);
      });
      expect(field).toHaveAttribute('type', 'password');
      expect(screen.getByRole('button', { name: 'Show password' })).toBeInTheDocument();
    });

    it('hides the password immediately when the eye is clicked again', () => {
      vi.useFakeTimers();
      renderLogin(vi.fn().mockResolvedValue(undefined));

      const field = screen.getByLabelText(/^Password/);
      fireEvent.click(screen.getByRole('button', { name: 'Show password' }));
      expect(field).toHaveAttribute('type', 'text');

      fireEvent.click(screen.getByRole('button', { name: 'Hide password' }));
      expect(field).toHaveAttribute('type', 'password');
    });
  });
});
