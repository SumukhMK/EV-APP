import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { MemoryRouter, useLocation } from 'react-router-dom';
import { ArrivalNotice } from '../components/ArrivalNotice';
import { ToastProvider } from './ToastProvider';
import { useToast } from './toastContext';
import { base } from '../theme/tokens';

it('shows one top notification at a time and preserves its action', async () => {
  const action = vi.fn();
  function Trigger() {
    const notify = useToast();
    return (
      <button onClick={() => {
        notify('Payment recorded', { action: { label: 'Reverse', run: action } });
        notify('Vehicle updated');
      }}>Save</button>
    );
  }

  const { container } = render(<ToastProvider><Trigger /></ToastProvider>);
  const user = userEvent.setup();
  await user.click(screen.getByRole('button', { name: 'Save' }));
  const status = await screen.findByRole('status');
  expect(status).toHaveTextContent('Payment recorded');
  expect(status.closest('.MuiSnackbar-root')).toHaveClass('MuiSnackbar-anchorOriginTopCenter');
  expect(container).not.toContainElement(status);
  expect(screen.queryByText('Vehicle updated')).not.toBeInTheDocument();
  await user.click(screen.getByRole('button', { name: 'Reverse' }));
  expect(action).toHaveBeenCalledTimes(1);
  expect(await screen.findByText('Vehicle updated')).toBeInTheDocument();
});

it('uses the inverse surface colors for the message and its controls', async () => {
  function Trigger() {
    const notify = useToast();
    return <button onClick={() => notify('Job card J09 opened', {
      action: { label: 'Open J09', run: vi.fn() },
    })}>Create job</button>;
  }

  render(<ToastProvider><Trigger /></ToastProvider>);
  await userEvent.setup().click(screen.getByRole('button', { name: 'Create job' }));
  const status = await screen.findByRole('status');
  expect(status).toHaveStyle({ backgroundColor: base.inverseSurface, color: base.inverseText });
  expect(screen.getByRole('button', { name: 'Open J09' })).toHaveStyle({ color: base.inverseText });
  expect(screen.getByRole('button', { name: 'Dismiss notification' })).toHaveStyle({ color: base.inverseText });
});

it('consumes a routed confirmation and preserves the other navigation state', async () => {
  function LocationState() {
    const location = useLocation();
    return <output aria-label="Navigation state">{JSON.stringify(location.state)}</output>;
  }
  render(
    <ToastProvider>
      <MemoryRouter initialEntries={[{ pathname: '/return', state: { notice: 'Bike assigned', returnTo: '/riders' } }]}>
        <ArrivalNotice />
        <LocationState />
      </MemoryRouter>
    </ToastProvider>,
  );
  expect(await screen.findByText('Bike assigned')).toBeInTheDocument();
  expect(screen.getByLabelText('Navigation state')).toHaveTextContent(JSON.stringify({ returnTo: '/riders' }));
});
