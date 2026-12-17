import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { getRider, listRiders } from '../../../lib/api/riders.mock';
import { request } from '../../../lib/api/client';
import { RiderLoginSetup } from './RiderLoginSetup';

vi.mock('../../../lib/api/client', async (importOriginal) => ({
  ...await importOriginal<typeof import('../../../lib/api/client')>(), request: vi.fn(),
}));

describe('rider login password visibility', () => {
  it('reveals and hides the entered password without submitting, and masks it on reopening', async () => {
    const page = await listRiders({ size: 1 });
    const rider = await getRider(page.content[0].id);
    render(<QueryClientProvider client={new QueryClient()}><RiderLoginSetup rider={rider} /></QueryClientProvider>);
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
