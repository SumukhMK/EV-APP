import { ToastProvider } from '../../../app/ToastProvider';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { getRider, listRiders } from '../../../lib/api/riders.mock';
import { request } from '../../../lib/api/client';
import { RiderLoginAccess } from './RiderLoginSetup';

vi.mock('../../../lib/api/client', async (importOriginal) => ({
  ...await importOriginal<typeof import('../../../lib/api/client')>(), request: vi.fn(),
}));

describe('rider login password visibility', () => {
  it('reveals and hides the entered password without submitting, and masks it on reopening', async () => {
    const page = await listRiders({ size: 1 });
    const rider = await getRider(page.content[0].id);
    render(<ToastProvider><QueryClientProvider client={new QueryClient()}><RiderLoginAccess rider={{ ...rider, hasLoginAccount: false }} /></QueryClientProvider></ToastProvider>);
    fireEvent.click(screen.getByRole('button', { name: 'Set up rider login' }));
    const password = screen.getByLabelText(/Rider password/);
    fireEvent.change(password, { target: { value: 'Example-password-1!' } });
    expect(password).toHaveAttribute('type', 'password');
    fireEvent.click(screen.getByRole('button', { name: 'Show password' }));
    expect(password).toHaveAttribute('type', 'text');
    expect(password).toHaveValue('Example-password-1!');
    fireEvent.click(screen.getByRole('button', { name: 'Hide password' }));
    expect(password).toHaveAttribute('type', 'password');
    expect(password).toHaveValue('Example-password-1!');
    fireEvent.click(screen.getByRole('button', { name: 'Show password' }));
    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    fireEvent.click(screen.getByRole('button', { name: 'Set up rider login' }));
    expect(screen.getByLabelText(/Rider password/)).toHaveAttribute('type', 'password');
    expect(request).not.toHaveBeenCalled();
  });
});

describe('rider login reset', () => {
  it('starts from the current email, sends a PUT with the new credentials and confirms the sign-out', async () => {
    const page = await listRiders({ size: 1 });
    const rider = { ...await getRider(page.content[0].id), hasLoginAccount: true };
    const send = vi.mocked(request);
    send.mockReset();
    send.mockImplementation(async (_path, options) => (options?.method === 'PUT' ? undefined : { email: 'rider@fleet.test' }) as never);
    render(<ToastProvider><QueryClientProvider client={new QueryClient()}><RiderLoginAccess rider={rider} /></QueryClientProvider></ToastProvider>);

    fireEvent.click(screen.getByRole('button', { name: 'Reset rider login' }));
    expect(screen.getByText(/signs .* out of the rider app on every phone/)).toBeInTheDocument();
    const email = await screen.findByLabelText(/Rider email/);
    expect(email).toHaveValue('rider@fleet.test');
    fireEvent.change(email, { target: { value: 'new-rider@fleet.test' } });
    fireEvent.change(screen.getByLabelText(/New rider password/), { target: { value: 'Fresh-password-2' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Reset rider login' }));

    await waitFor(() => expect(send).toHaveBeenCalledWith(`/riders/${encodeURIComponent(rider.id)}/login`, {
      method: 'PUT', body: { email: 'new-rider@fleet.test', password: 'Fresh-password-2' },
    }));
    expect(await screen.findByText(/login was reset\. They have been signed out/)).toBeInTheDocument();
  });

  it('shows the server refusal in the dialog and keeps it open', async () => {
    const page = await listRiders({ size: 1 });
    const rider = { ...await getRider(page.content[0].id), hasLoginAccount: true };
    const send = vi.mocked(request);
    send.mockReset();
    send.mockImplementation(async (_path, options) => {
      if (options?.method === 'PUT') throw new Error('This email is already in use');
      return { email: 'rider@fleet.test' } as never;
    });
    render(<ToastProvider><QueryClientProvider client={new QueryClient()}><RiderLoginAccess rider={rider} /></QueryClientProvider></ToastProvider>);
    fireEvent.click(screen.getByRole('button', { name: 'Reset rider login' }));
    await screen.findByDisplayValue('rider@fleet.test');
    fireEvent.change(screen.getByLabelText(/New rider password/), { target: { value: 'Fresh-password-2' } });
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Reset rider login' }));
    expect(await within(screen.getByRole('dialog')).findByText('This email is already in use')).toBeInTheDocument();
    expect(await screen.findByRole('status')).toHaveTextContent('This email is already in use');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});
