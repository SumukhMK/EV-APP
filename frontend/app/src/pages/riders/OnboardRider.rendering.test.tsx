import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { OnboardRider } from './OnboardRider';
import { RiderAddressStep } from './_components/RiderAddressStep';

vi.mock('./_components/RiderAddressStep', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./_components/RiderAddressStep')>();
  return { RiderAddressStep: vi.fn(actual.RiderAddressStep) };
});

describe('onboarding field subscriptions', () => {
  it('updates the summary without rerendering unrelated address fields', () => {
    render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><OnboardRider /></MemoryRouter></QueryClientProvider>);
    const before = vi.mocked(RiderAddressStep).mock.calls.length;
    fireEvent.change(screen.getByPlaceholderText('As on Aadhaar'), { target: { value: 'Test Rider' } });
    expect(screen.getByText('Test Rider')).toBeVisible();
    expect(vi.mocked(RiderAddressStep).mock.calls).toHaveLength(before);
    fireEvent.change(screen.getByPlaceholderText('10 digit mobile number'), { target: { value: '9876500001' } });
    expect(screen.getByText('9876500001')).toBeVisible();
    expect(vi.mocked(RiderAddressStep).mock.calls).toHaveLength(before);
    const plan = screen.getByRole('combobox', { name: /Weekly plan/ });
    fireEvent.change(plan, { target: { value: '1800' } });
    expect(vi.mocked(RiderAddressStep).mock.calls).toHaveLength(before);
    fireEvent.change(screen.getByPlaceholderText('Address as per Aadhaar'), { target: { value: 'Test address' } });
    expect(vi.mocked(RiderAddressStep).mock.calls.length).toBeGreaterThan(before);
  });
});
