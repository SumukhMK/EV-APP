import { beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ToastProvider } from '../../app/ToastProvider';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { onboardRider } from '../../lib/api/riders';
import { confirmScan, getScanCapabilities, scanAadhaarFile } from '../../lib/api/scans';
import type { Rider, ScanResult } from '../../types';
import { OnboardRider } from './OnboardRider';
import { COPY_NOT_LINKED } from './_components/useScanPrefill';
import onboardSource from './OnboardRider.tsx?raw';
import stepSource from './_components/RiderIdentityStep.tsx?raw';
import prefillSource from './_components/useScanPrefill.ts?raw';

vi.mock('../../lib/api/riders', () => ({ onboardRider: vi.fn() }));
// The real mock scans module, with confirmScan observable.
vi.mock('../../lib/api/scans', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../lib/api/scans')>();
  return {
    ...actual,
    confirmScan: vi.fn(() => Promise.resolve()),
    getScanCapabilities: vi.fn(actual.getScanCapabilities),
    scanAadhaarFile: vi.fn(actual.scanAadhaarFile),
  };
});

const createdRider: Rider = {
  id: 'BLRSS0428',
  name: 'Ravi K',
  phone: '9876543210',
  status: 'ACTIVE',
  kycStatus: 'PENDING',
  planAmount: 175000,
  depositHeld: 300000,
  billingDay: 'MONDAY',
  currentVehicleId: null,
  onboardedOn: '2026-10-07',
  paymentStatus: 'PENDING',
  duesPaise: 0,
  platform: 'Zomato',
  paymentDay: 'MONDAY',
  paymentMode: 'UPI',
};

function show() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <ToastProvider><MemoryRouter initialEntries={['/riders/onboard']}>
        <Routes>
          <Route path="/riders/onboard" element={<OnboardRider />} />
          <Route path="/riders/:id" element={<div>Rider detail page</div>} />
        </Routes>
      </MemoryRouter></ToastProvider>
    </QueryClientProvider>,
  );
}

const pdf = (name: string) => new File(['%PDF'], name, { type: 'application/pdf' });

/** Open the dialog, upload, and accept what it read. */
async function scanCard(user: ReturnType<typeof userEvent.setup>, file = pdf('card.pdf')) {
  await user.click(screen.getByRole('button', { name: 'Scan Aadhaar' }));
  await user.upload(await screen.findByLabelText('Aadhaar file'), file);
}

async function acceptScan(user: ReturnType<typeof userEvent.setup>) {
  await user.click(await screen.findByRole('button', { name: 'Use these details' }));
  await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
}

/** Everything the scan does not fill. */
async function fillTheRest(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByPlaceholderText('12 digit Aadhaar number'), '234567890124');
  await user.type(screen.getByPlaceholderText('10 digit mobile number'), '9876543210');
  await user.type(screen.getByPlaceholderText('10 digit WhatsApp number'), '9876543211');
  await user.type(screen.getByPlaceholderText('10 digit alternate number'), '9876543212');
  await user.type(screen.getByPlaceholderText('House, street, area'), '12 Main Street, Bengaluru');
  await user.click(screen.getByRole('combobox', { name: /State/ }));
  await user.click(await screen.findByRole('option', { name: 'Karnataka' }));
  await user.click(screen.getByRole('combobox', { name: /City/ }));
  await user.click(await screen.findByRole('option', { name: 'Bengaluru' }));
  await user.type(screen.getByLabelText(/PIN code/), '560001');
  await user.type(screen.getByPlaceholderText('Type or pick a platform'), 'Zomato');
  await user.type(screen.getByLabelText(/Deposit paid/), '0');
}

const MISMATCH = "The number doesn't match the QR's last 4 digits.";

beforeAll(async () => {
  // Compile the real lazy dialog before timing the first upload interaction.
  await import('./_components/ScanAadhaarDialog');
});

beforeEach(() => {
  vi.mocked(onboardRider).mockReset();
  vi.mocked(confirmScan).mockReset();
  vi.mocked(confirmScan).mockResolvedValue(undefined);
});

describe('scan Aadhaar on the onboarding form', () => {
  it('fills name, date of birth, gender and address, with badges and the QR hint', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);

    // The dialog shows what it read before anything touches the form.
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Ravi Kumar')).toBeInTheDocument();
    expect(within(dialog).getByText('The QR only holds the last 4 digits. Type the full number.')).toBeInTheDocument();
    await acceptScan(user);

    expect(screen.getByPlaceholderText('As on Aadhaar')).toHaveValue('Ravi Kumar');
    expect(screen.getByLabelText(/Date of birth/)).toHaveValue('1994-03-15');
    expect(screen.getByRole('combobox', { name: /Gender/ })).toHaveTextContent('Male');
    expect(screen.getByPlaceholderText('Address as per Aadhaar')).toHaveValue(
      '12 MG Road, Shanthinagar, Bengaluru, Karnataka 560027',
    );
    // A signed QR earns "Verified" on each field it filled.
    expect(screen.getAllByText('Verified')).toHaveLength(4);
    expect(screen.getByText(/The QR only holds the last 4 digits/)).toBeInTheDocument();
  }, 20000);

  it('lifts the name and address labels clear of the values a scan filled', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    const labelOf = (placeholder: string) =>
      document.querySelector(`label[for="${screen.getByPlaceholderText(placeholder).id}"]`);
    expect(labelOf('As on Aadhaar')).toHaveAttribute('data-shrink', 'false');

    await scanCard(user);
    await acceptScan(user);

    expect(labelOf('As on Aadhaar')).toHaveAttribute('data-shrink', 'true');
    expect(labelOf('Address as per Aadhaar')).toHaveAttribute('data-shrink', 'true');
  }, 20000);

  it('shows the gender as the form words it, not as its code', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);

    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Male')).toBeInTheDocument();
    expect(within(dialog).queryByText('MALE')).not.toBeInTheDocument();
  }, 20000);

  it('opens above the page tour', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await user.click(screen.getByRole('button', { name: 'Scan Aadhaar' }));
    await screen.findByLabelText('Aadhaar file');
    const root = document.querySelector('.MuiDialog-root');
    expect(Number(getComputedStyle(root as Element).zIndex)).toBeGreaterThan(1301);
  }, 20000);

  it('a second scan empties what the first filled and it does not, but keeps what staff typed', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);
    // Staff corrected the date of birth by hand after the first scan.
    const dob = screen.getByLabelText(/Date of birth/);
    await user.clear(dob);
    await user.type(dob, '1994-03-16');

    // Another person's card, read without an address or a date of birth.
    const second: ScanResult = {
      scanId: 'scan-2',
      kind: 'AADHAAR',
      source: 'OCR',
      signature: null,
      fields: { name: { value: 'Sita Devi', confidence: 'LOW', source: 'OCR' } },
      chassisCandidates: [],
      warnings: [],
    };
    vi.mocked(scanAadhaarFile).mockResolvedValueOnce(second);
    await scanCard(user);
    await acceptScan(user);

    expect(screen.getByPlaceholderText('As on Aadhaar')).toHaveValue('Sita Devi');
    expect(screen.getByPlaceholderText('Address as per Aadhaar')).toHaveValue('');
    expect(screen.getByRole('combobox', { name: /Gender/ })).not.toHaveTextContent('Male');
    expect(screen.getByLabelText(/Date of birth/)).toHaveValue('1994-03-16');
    // The state, city and PIN came from the first card's address, so they go too.
    expect(screen.getByRole('combobox', { name: /State/ })).toHaveValue('');
    expect(screen.getByLabelText(/PIN code/)).toHaveValue('');
  }, 20000);

  it('fills the state, city and PIN on the address step from the scanned address', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);

    expect(screen.getByRole('combobox', { name: /State/ })).toHaveValue('Karnataka');
    expect(screen.getByRole('combobox', { name: /City/ })).toHaveValue('Bengaluru');
    const pin = screen.getByLabelText(/PIN code/);
    expect(pin).toHaveValue('560027');
    expect(document.querySelector(`label[for="${pin.id}"]`)).toHaveAttribute('data-shrink', 'true');
  }, 20000);

  it('flags a typed number whose last 4 differ from the QR, and clears it once it matches', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);

    const aadhaar = screen.getByPlaceholderText('12 digit Aadhaar number');
    await user.type(aadhaar, '498765432102');
    expect(await screen.findByText(MISMATCH)).toBeInTheDocument();

    await user.clear(aadhaar);
    await user.type(aadhaar, '234567890124');
    await waitFor(() => expect(screen.queryByText(MISMATCH)).not.toBeInTheDocument());
  }, 20000);

  it('blocks the submit while the number disagrees with the QR', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);
    await fillTheRest(user);
    const aadhaar = screen.getByPlaceholderText('12 digit Aadhaar number');
    await user.clear(aadhaar);
    await user.type(aadhaar, '498765432102');
    await user.click(screen.getByRole('button', { name: 'Onboard rider' }));
    expect(await screen.findByText(/One field needs attention/)).toBeInTheDocument();
    expect(onboardRider).not.toHaveBeenCalled();
  }, 20000);

  it('reports the edited name to confirmScan after the rider is saved', async () => {
    vi.mocked(onboardRider).mockResolvedValue(createdRider);
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);
    await fillTheRest(user);

    const name = screen.getByPlaceholderText('As on Aadhaar');
    await user.clear(name);
    await user.type(name, 'Ravi K');
    await user.click(screen.getByRole('button', { name: 'Onboard rider' }));

    await waitFor(() => expect(confirmScan).toHaveBeenCalled());
    const [scanId, body] = vi.mocked(confirmScan).mock.calls[0];
    expect(scanId).toEqual(expect.any(String));
    expect(body).toEqual({ riderId: 'BLRSS0428', editedFields: ['name'] });
  }, 20000);

  it('still confirms the save and moves on when confirmScan fails', async () => {
    vi.mocked(onboardRider).mockResolvedValue(createdRider);
    vi.mocked(confirmScan).mockRejectedValue(new Error('down'));
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);
    await fillTheRest(user);
    await user.click(screen.getByRole('button', { name: 'Onboard rider' }));

    expect(await screen.findByText('Ravi K onboarded as BLRSS0428')).toBeInTheDocument();
    await waitFor(() => expect(error).toHaveBeenCalledWith('Could not confirm the Aadhaar scan', expect.any(Error)));
    expect(await screen.findByText('Rider detail page', undefined, { timeout: 3000 })).toBeInTheDocument();
    error.mockRestore();
  }, 20000);

  it('tries the confirm again once before giving up', async () => {
    vi.mocked(onboardRider).mockResolvedValue(createdRider);
    vi.mocked(confirmScan).mockRejectedValueOnce(new Error('blip')).mockResolvedValueOnce(undefined);
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);
    await fillTheRest(user);
    await user.click(screen.getByRole('button', { name: 'Onboard rider' }));

    await waitFor(() => expect(confirmScan).toHaveBeenCalledTimes(2));
    expect(screen.queryByText(COPY_NOT_LINKED)).not.toBeInTheDocument();
  }, 20000);

  it('asks for the password of a locked PDF, shakes an empty one, and opens it with RAVI1994', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user, pdf('locked-aadhaar.pdf'));

    const password = await screen.findByLabelText('PDF password');
    expect(password).toHaveAttribute('type', 'password');
    expect(screen.getByText(/This PDF is locked/)).toBeInTheDocument();

    // Empty: nothing is sent, the field shakes and keeps the cursor.
    await user.click(screen.getByRole('button', { name: 'Open PDF' }));
    expect(password.closest('.MuiFormControl-root')).toHaveClass('shake-field');
    expect(password).toHaveFocus();

    await user.type(password, 'WRONG123');
    const scanCalls = vi.mocked(scanAadhaarFile).mock.calls.length;
    await user.click(screen.getByRole('button', { name: 'Show password' }));
    expect(password).toHaveAttribute('type', 'text');
    expect(password).toHaveValue('WRONG123');
    await user.click(screen.getByRole('button', { name: 'Hide password' }));
    expect(password).toHaveAttribute('type', 'password');
    expect(password).toHaveValue('WRONG123');
    expect(vi.mocked(scanAadhaarFile).mock.calls).toHaveLength(scanCalls);
    await user.click(screen.getByRole('button', { name: 'Show password' }));
    await user.click(screen.getByRole('button', { name: 'Open PDF' }));
    expect(await screen.findByText("That password didn't open the PDF.")).toBeInTheDocument();
    expect(screen.getByLabelText('PDF password')).toHaveAttribute('type', 'password');

    await user.type(screen.getByLabelText('PDF password'), 'RAVI1994');
    await user.click(screen.getByRole('button', { name: 'Open PDF' }));
    await acceptScan(user);
    expect(screen.getByPlaceholderText('As on Aadhaar')).toHaveValue('Ravi Kumar');
  }, 20000);

  it('offers the camera and a file picker separately, so a phone can still pick a PDF', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await user.click(screen.getByRole('button', { name: 'Scan Aadhaar' }));
    const photo = await screen.findByLabelText('Aadhaar photo');
    const file = screen.getByLabelText('Aadhaar file');
    expect(photo).toHaveAttribute('capture', 'environment');
    expect(photo).toHaveAttribute('accept', 'image/*');
    expect(file).not.toHaveAttribute('capture');
    expect(file).toHaveAttribute('accept', 'image/jpeg,image/png,application/pdf');

    // A photo goes through the same path as a file.
    await user.upload(photo, new File(['x'], 'card.jpg', { type: 'image/jpeg' }));
    expect(await screen.findByRole('button', { name: 'Use these details' })).toBeInTheDocument();
  }, 20000);

  it('keeps the dialog out of the onboarding chunk: only a lazy import reaches it', () => {
    expect(stepSource).toMatch(/lazy\(\(\) => import\('\.\/ScanAadhaarDialog'\)\)/);
    // No static import of the dialog anywhere on the eager path.
    for (const source of [stepSource, prefillSource, onboardSource]) {
      expect(source).not.toMatch(/^import[^\n]*ScanAadhaarDialog/m);
    }
  });
});

describe('same as permanent address', () => {
  it('copies the permanent address, follows it while ticked, and empties the box when unticked', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    const permanent = screen.getByPlaceholderText('Address as per Aadhaar');
    const local = screen.getByPlaceholderText('House, street, area');
    await user.type(permanent, '12 MG Road, Bengaluru');

    await user.click(screen.getByRole('checkbox', { name: 'Same as permanent address' }));
    expect(local).toHaveValue('12 MG Road, Bengaluru');
    expect(local).toHaveAttribute('readonly');
    expect(document.querySelector(`label[for="${local.id}"]`)).toHaveAttribute('data-shrink', 'true');

    await user.type(permanent, ', Karnataka');
    expect(local).toHaveValue('12 MG Road, Bengaluru, Karnataka');

    await user.click(screen.getByRole('checkbox', { name: 'Same as permanent address' }));
    expect(local).toHaveValue('');
    expect(local).not.toHaveAttribute('readonly');
  }, 20000);

  it('copies an address the scan filled', async () => {
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);
    await user.click(screen.getByRole('checkbox', { name: 'Same as permanent address' }));
    expect(screen.getByPlaceholderText('House, street, area')).toHaveValue(
      '12 MG Road, Shanthinagar, Bengaluru, Karnataka 560027',
    );
  }, 20000);
});

describe('keep a copy', () => {
  const KEEP = 'Keep a copy (number hidden)';

  it('hides the checkbox when the server cannot store copies', async () => {
    vi.mocked(getScanCapabilities).mockResolvedValue({ ocr: true, storage: false });
    show();
    const user = userEvent.setup({ delay: null });
    await user.click(screen.getByRole('button', { name: 'Scan Aadhaar' }));
    await screen.findByLabelText('Aadhaar file');
    await waitFor(() => expect(getScanCapabilities).toHaveBeenCalled());
    expect(screen.queryByLabelText(KEEP)).not.toBeInTheDocument();
  }, 20000);

  it('sends keepCopy when ticked and shows the COPY_NOT_KEPT warning', async () => {
    vi.mocked(getScanCapabilities).mockResolvedValue({ ocr: true, storage: true });
    show();
    const user = userEvent.setup({ delay: null });
    await user.click(screen.getByRole('button', { name: 'Scan Aadhaar' }));
    await user.click(await screen.findByLabelText(KEEP));
    await user.upload(screen.getByLabelText('Aadhaar file'), pdf('card.pdf'));

    expect(await screen.findByText('Copies are kept only for photos of the card.')).toBeInTheDocument();
    expect(vi.mocked(scanAadhaarFile).mock.calls.at(-1)?.[2]).toBe(true);
  }, 20000);

  it('says so, without holding up the save, when a kept copy could not be tied to the rider', async () => {
    vi.mocked(getScanCapabilities).mockResolvedValue({ ocr: true, storage: true });
    vi.mocked(onboardRider).mockResolvedValue(createdRider);
    vi.mocked(confirmScan).mockRejectedValue(new Error('down'));
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    show();
    const user = userEvent.setup({ delay: null });
    await user.click(screen.getByRole('button', { name: 'Scan Aadhaar' }));
    await user.click(await screen.findByLabelText(KEEP));
    await user.upload(screen.getByLabelText('Aadhaar photo'), new File(['x'], 'card.jpg', { type: 'image/jpeg' }));
    await acceptScan(user);
    await fillTheRest(user);
    await user.click(screen.getByRole('button', { name: 'Onboard rider' }));

    // The save is confirmed as usual; the notice comes alongside, not instead.
    expect(await screen.findByText('Ravi K onboarded as BLRSS0428')).toBeInTheDocument();
    expect(await screen.findByText(COPY_NOT_LINKED)).toBeInTheDocument();
    expect(confirmScan).toHaveBeenCalledTimes(2);
    expect(await screen.findByText('Rider detail page', undefined, { timeout: 3000 })).toBeInTheDocument();
    error.mockRestore();
  }, 20000);

  it('stays quiet about a failed confirm when no copy was kept', async () => {
    vi.mocked(onboardRider).mockResolvedValue(createdRider);
    vi.mocked(confirmScan).mockRejectedValue(new Error('down'));
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    show();
    const user = userEvent.setup({ delay: null });
    await scanCard(user);
    await acceptScan(user);
    await fillTheRest(user);
    await user.click(screen.getByRole('button', { name: 'Onboard rider' }));

    await waitFor(() => expect(error).toHaveBeenCalled());
    expect(screen.queryByText(COPY_NOT_LINKED)).not.toBeInTheDocument();
    error.mockRestore();
  }, 20000);
});
