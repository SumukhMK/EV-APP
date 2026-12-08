import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { getFormOptions } from '../../lib/api/reference';
import { createVehicle } from '../../lib/api/vehicles';
import { confirmScan, getScanCapabilities, scanChassisFile } from '../../lib/api/scans';
import { DEMO_SAMPLE_MESSAGE } from '../../lib/api/scans.mock';
import type { Vehicle } from '../../types';
import { AddVehicle } from './AddVehicle';
import addSource from './AddVehicle.tsx?raw';

vi.mock('../../lib/api/reference', () => ({ getFormOptions: vi.fn() }));
vi.mock('../../lib/api/vehicles', () => ({ createVehicle: vi.fn() }));
// The real mock scans module, with the calls observable.
vi.mock('../../lib/api/scans', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../lib/api/scans')>();
  return {
    ...actual,
    confirmScan: vi.fn(() => Promise.resolve()),
    getScanCapabilities: vi.fn(actual.getScanCapabilities),
    scanChassisFile: vi.fn(actual.scanChassisFile),
  };
});

const create = vi.mocked(createVehicle);
const confirm = vi.mocked(confirmScan);
const capabilities = vi.mocked(getScanCapabilities);

function show() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={['/vehicles/new']}>
        <AddVehicle />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const photo = (name = 'plate.jpg') => new File(['jpeg'], name, { type: 'image/jpeg' });

/** Open the dialog and upload a photo; the readings show once it is read. */
async function scanPhoto(user: ReturnType<typeof userEvent.setup>, file = photo()) {
  await user.click(await screen.findByRole('button', { name: 'Scan chassis' }));
  await user.upload(await screen.findByLabelText('Chassis file'), file);
  return screen.findByRole('radiogroup', { name: 'Chassis readings' });
}

beforeEach(() => {
  vi.mocked(getFormOptions).mockResolvedValue({ hubs: [], models: [] });
  create.mockReset();
  confirm.mockClear();
  capabilities.mockClear();
});

describe('scan chassis', () => {
  it('fills the field with the reading the operator picks', async () => {
    show();
    const user = userEvent.setup();

    const readings = await scanPhoto(user);
    const chips = within(readings).getAllByRole('radio');
    expect(chips).toHaveLength(3);
    // The best reading is chosen already.
    expect(chips[0]).toHaveAttribute('aria-checked', 'true');

    await user.click(chips[1]);
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    expect(screen.getByLabelText(/Chassis number/)).toHaveValue('MD2A11CZ0NWA12346');
    expect(screen.getByText('Check this')).toBeInTheDocument();
  });

  it('tells a demo user the readings are sample data, not read from their photo', async () => {
    show();
    const user = userEvent.setup();
    await scanPhoto(user, photo('my-own-plate.jpg'));
    expect(screen.getByText(DEMO_SAMPLE_MESSAGE)).toBeInTheDocument();
  });

  it('fills the registration from an RC', async () => {
    show();
    const user = userEvent.setup();

    await scanPhoto(user, photo('rc.jpg'));
    await user.click(screen.getByRole('button', { name: 'Use this number' }));

    expect(await screen.findByLabelText('Registration number')).toHaveValue('KA01AB1234');
  });

  it('reports the chassis as edited when the operator changes it before saving', async () => {
    create.mockResolvedValue({ id: 'BLRSS0999' } as Vehicle);
    vi.mocked(getFormOptions).mockResolvedValue({
      hubs: [],
      models: [{ id: 'm1', name: 'Eagle-SunM', make: 'e-Connects', active: true }],
    });
    show();
    const user = userEvent.setup();

    await scanPhoto(user);
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    const chassis = screen.getByLabelText(/Chassis number/);
    await user.clear(chassis);
    await user.type(chassis, 'MD2A11CZ0NWA12399');
    await user.type(screen.getByPlaceholderText('BLRSS0451'), 'BLRSS0999');
    await user.type(screen.getByPlaceholderText('YYYY-MM-DD'), '20240105');
    await user.type(screen.getByPlaceholderText('e-Connects'), 'Ather');
    await user.click(screen.getByRole('combobox', { name: /Model/ }));
    await user.click(await screen.findByRole('option', { name: 'Eagle-SunM' }));

    await user.click(screen.getByRole('button', { name: 'Save vehicle' }));

    await waitFor(() => expect(confirm).toHaveBeenCalled());
    expect(confirm.mock.calls[0][1]).toEqual({ vehicleId: 'BLRSS0999', editedFields: ['chassisNumber'] });
  });

  it('applies the registration alone when no chassis number was read', async () => {
    vi.mocked(scanChassisFile).mockResolvedValueOnce({
      scanId: 'scan-1',
      kind: 'CHASSIS',
      source: 'OCR',
      signature: null,
      fields: { registrationNumber: { value: 'KA01AB1234', confidence: 'LOW', source: 'OCR' } },
      chassisCandidates: [],
      warnings: [],
    });
    show();
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Scan chassis' }));
    await user.upload(await screen.findByLabelText('Chassis file'), photo('rc.jpg'));
    expect(await screen.findByText(/the registration was/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Use this registration' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    expect(screen.getByLabelText('Registration number')).toHaveValue('KA01AB1234');
    expect(screen.getByLabelText(/Chassis number/)).toHaveValue('');
  });

  it('lifts the chassis and registration labels clear of the values a scan filled', async () => {
    show();
    const user = userEvent.setup();
    const labelOf = (name: RegExp | string) =>
      document.querySelector(`label[for="${screen.getByLabelText(name).id}"]`);
    expect(labelOf(/Chassis number/)).toHaveAttribute('data-shrink', 'false');

    await scanPhoto(user, photo('rc.jpg'));
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    expect(labelOf(/Chassis number/)).toHaveAttribute('data-shrink', 'true');
    expect(labelOf('Registration number')).toHaveAttribute('data-shrink', 'true');
  });

  it('badges the chassis as the scan rated it, and only while it holds the scanned value', async () => {
    vi.mocked(scanChassisFile).mockResolvedValueOnce({
      scanId: 'scan-1',
      kind: 'CHASSIS',
      source: 'NONE',
      signature: null,
      fields: { chassisNumber: { value: 'MD2A11CZ0NWA12345', confidence: 'HIGH', source: 'NONE' } },
      chassisCandidates: [{ value: 'MD2A11CZ0NWA12345', confidence: 'HIGH', problems: [] }],
      warnings: [],
    });
    show();
    const user = userEvent.setup();
    await scanPhoto(user);
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    // Not the hard-coded "Check this" of an OCR read: this reading was HIGH.
    expect(screen.getByText('From scan')).toBeInTheDocument();
    expect(screen.queryByText('Check this')).not.toBeInTheDocument();

    const chassis = screen.getByLabelText(/Chassis number/);
    await user.clear(chassis);
    await user.type(chassis, 'MD2A11CZ0NWA12399');
    expect(screen.queryByText('From scan')).not.toBeInTheDocument();
  });

  it('a second scan empties the registration the first filled and it did not', async () => {
    show();
    const user = userEvent.setup();
    await scanPhoto(user, photo('rc.jpg'));
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByLabelText('Registration number')).toHaveValue('KA01AB1234');

    // Another bike's plate: no registration on it.
    await scanPhoto(user, photo('plate.jpg'));
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    expect(screen.getByLabelText('Registration number')).toHaveValue('');
    expect(screen.getByLabelText(/Chassis number/)).toHaveValue('MD2A11CZ0NWA12345');
  });

  it('keeps a registration the operator typed over the first scan', async () => {
    show();
    const user = userEvent.setup();
    await scanPhoto(user, photo('rc.jpg'));
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    const reg = screen.getByLabelText('Registration number');
    await user.clear(reg);
    await user.type(reg, 'KA02CD5678');

    await scanPhoto(user, photo('plate.jpg'));
    await user.click(screen.getByRole('button', { name: 'Use this number' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    expect(screen.getByLabelText('Registration number')).toHaveValue('KA02CD5678');
  });

  it('hides the scan button when the server cannot read photos', async () => {
    capabilities.mockResolvedValueOnce({ ocr: false, storage: false });
    show();

    await waitFor(() => expect(capabilities).toHaveBeenCalled());
    await screen.findByLabelText(/Chassis number/);
    expect(screen.queryByRole('button', { name: 'Scan chassis' })).not.toBeInTheDocument();
  });

  it('loads the dialog lazily and takes photos only', async () => {
    expect(addSource).toMatch(/lazy\(\(\) => import\('\.\/_components\/ScanChassisDialog'\)\)/);
    show();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Scan chassis' }));
    expect(await screen.findByLabelText('Chassis photo')).toHaveAttribute('capture', 'environment');
    expect(screen.getByLabelText('Chassis photo')).toHaveAttribute('accept', 'image/*');
    expect(screen.getByLabelText('Chassis file')).toHaveAttribute('accept', 'image/*');
    expect(screen.getByLabelText('Chassis file')).not.toHaveAttribute('capture');
  });
});
