import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createApiClient } from '../../packages/shared/src/api/client.ts';
import { createRiderWorkspaceApi } from '../../packages/shared/src/api/riderWorkspace.ts';
import { canDownloadRiderReceipt, unavailableReceiptLabel } from '../../packages/shared/src/riderPresentation.ts';
import { riderRequestSchema } from '../../packages/shared/src/schemas/riderRequest.ts';
import { hasRiderAccess, mobileLoginAccount } from '../src/session/access.ts';
import { createTokenStore } from '../src/session/tokenStore.ts';

test('the rider release rejects every staff role and uses rider account login', () => {
  for (const role of ['SUPER_ADMIN', 'FLEET_ADMIN', 'FLEET_STAFF', 'SERVICE_MANAGER'] as const) assert.equal(hasRiderAccess(role), false);
  assert.equal(hasRiderAccess(null), false);
  assert.equal(hasRiderAccess('RIDER'), true);
  assert.deepEqual(mobileLoginAccount, { accountType: 'RIDER' });
});
test('service and roadside forms trim Unicode input and enforce the existing server limits', () => {
  const request = { type: 'SERVICE', damage: 'MINOR', issue: '  टायर खराब है  ', location: '' };
  assert.equal(riderRequestSchema.parse(request).issue, 'टायर खराब है');
  assert.equal(riderRequestSchema.safeParse({ ...request, type: 'RSA' }).success, false);
  assert.equal(riderRequestSchema.safeParse({ ...request, type: 'RSA', location: '  North gate  ' }).success, true);
  for (const issue of ['', '  ', 'x'.repeat(2001)]) assert.equal(riderRequestSchema.safeParse({ ...request, issue }).success, false);
  assert.equal(riderRequestSchema.safeParse({ ...request, location: 'x'.repeat(101) }).success, false);
  assert.equal(riderRequestSchema.safeParse({ ...request, damage: 'UNKNOWN' }).success, false);
});
test('reversed, reversal and unissued payments cannot start a receipt download', () => {
  const payment = { paymentId: 'payment-1', receipt: 'receipt-1', date: '2026-12-12', amount: 175000, kind: 'PAYMENT', reversed: false };
  assert.equal(canDownloadRiderReceipt(payment), true);
  for (const row of [{ ...payment, reversed: true }, { ...payment, kind: 'REVERSAL' }]) {
    assert.equal(canDownloadRiderReceipt(row), false);
    assert.equal(unavailableReceiptLabel(row), 'Payment reversed');
  }
  for (const row of [{ ...payment, paymentId: null }, { ...payment, receipt: null }]) {
    assert.equal(canDownloadRiderReceipt(row), false);
    assert.equal(unavailableReceiptLabel(row), 'Receipt unavailable');
  }
});
function api() {
  const tokens = createTokenStore({ read: async () => null, write: async () => {}, remove: async () => {} });
  return createRiderWorkspaceApi(createApiClient({ baseUrl: 'https://api.example.test/api/v1', tokens }));
}
test('rider reads and service requests address only the authenticated rider', async context => {
  const calls: { url: string; method: string | undefined; body: unknown }[] = [];
  context.mock.method(globalThis, 'fetch', async (url: Parameters<typeof fetch>[0], options?: RequestInit) => {
    calls.push({ url: String(url), method: options?.method, body: options?.body ? JSON.parse(String(options.body)) : null });
    return new Response('{}', { headers: { 'Content-Type': 'application/json' } });
  });
  const rider = api();
  await rider.getWorkspace();
  const request = { type: 'RSA', damage: 'NONE', issue: 'Flat tyre', location: 'North gate' } as const;
  await rider.submitTicket(request);
  assert.deepEqual(calls, [
    { url: 'https://api.example.test/api/v1/rider/me', method: 'GET', body: null },
    { url: 'https://api.example.test/api/v1/rider/me/tickets', method: 'POST', body: request },
  ]);
});
test('receipt downloads keep authentication, encode the payment id and validate PDF bytes', async context => {
  const rider = api();
  let url = '';
  context.mock.method(globalThis, 'fetch', async (input: Parameters<typeof fetch>[0]) => {
    url = String(input); return new Response('%PDF-1.7\ntest', { headers: { 'Content-Type': 'application/pdf' } });
  });
  const pdf = await rider.downloadRiderReceipt('payment/1');
  assert.equal(url, 'https://api.example.test/api/v1/rider/me/payments/payment%2F1/receipt');
  assert.equal(await pdf.slice(0, 5).text(), '%PDF-');
  context.mock.method(globalThis, 'fetch', async () => new Response('proxy failure', { headers: { 'Content-Type': 'application/pdf' } }));
  await assert.rejects(rider.downloadRiderReceipt('payment-1'), /PDF/);
});
for (const status of [403, 404, 409, 422, 429, 500]) {
  test(`rider API preserves ${status} without retrying a service mutation`, async context => {
    let attempts = 0;
    context.mock.method(globalThis, 'fetch', async () => {
      attempts++;
      return new Response(JSON.stringify({ message: 'Server explanation', field: 'location', details: { code: 'SERVER_CODE' } }), { status });
    });
    await assert.rejects(api().submitTicket({ type: 'RSA', damage: 'NONE', issue: 'Flat tyre', location: 'North gate' }), { status, field: 'location' });
    assert.equal(attempts, 1);
  });
}
