import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createApiClient, ApiError } from '../../packages/shared/src/api/client.ts';
import { createVehiclesApi } from '../../packages/shared/src/api/vehicles.ts';
import { createAuthApi } from '../../packages/shared/src/api/auth.ts';
import { createTokenStore } from '../src/session/tokenStore.ts';

const response = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
type FetchInput = Parameters<typeof fetch>[0];
type FetchOptions = Parameters<typeof fetch>[1];
function setup() {
  const tokens = createTokenStore({ read: async () => null, write: async () => {}, remove: async () => {} });
  const client = createApiClient({ baseUrl: 'https://api.example.test/api/v1/', tokens });
  return { tokens, client };
}
test('parallel native requests share one token rotation', async context => {
  const { tokens, client } = setup();
  await tokens.setTokens('expired', 'refresh');
  let rotations = 0;
  context.mock.method(globalThis, 'fetch', async (url: FetchInput, options?: FetchOptions) => {
    if (String(url).endsWith('/auth/refresh')) { rotations++; return response({ accessToken: 'fresh', refreshToken: 'rotated' }); }
    return new Headers(options?.headers).get('Authorization') === 'Bearer fresh'
      ? response({ ok: true }) : response({ message: 'Expired' }, 401);
  });
  await Promise.all([client.request('/vehicles'), client.request('/dashboard/fleet-summary')]);
  assert.equal(rotations, 1);
  assert.equal(tokens.getRefreshToken(), 'rotated');
});
test('a late refresh cannot retry as the next signed-in account', async context => {
  const { tokens, client } = setup();
  await tokens.setTokens('old-access', 'old-refresh');
  let finish!: (value: Response) => void;
  let refreshed!: () => void;
  const started = new Promise<void>(resolve => { refreshed = resolve; });
  let calls = 0;
  context.mock.method(globalThis, 'fetch', async (url: FetchInput) => {
    calls++;
    if (String(url).endsWith('/auth/refresh')) { refreshed(); return new Promise<Response>(resolve => { finish = resolve; }); }
    return response({ message: 'Expired' }, 401);
  });
  const pending = client.request('/vehicles');
  const rejected = assert.rejects(pending, { status: 401 });
  await started;
  await tokens.clearTokens();
  await tokens.setTokens('other-access', 'other-refresh');
  finish(response({ accessToken: 'late-access', refreshToken: 'late-refresh' }));
  await rejected;
  assert.equal(tokens.getAccessToken(), 'other-access');
  assert.equal(calls, 2);
});
for (const status of [401, 403, 404, 409, 422, 429, 500]) {
  test(`preserves the backend failure contract for ${status}`, async context => {
    const { client } = setup();
    context.mock.method(globalThis, 'fetch', async () => response({ message: 'Server explanation', field: 'hub', details: { code: 'SERVER_CODE' } }, status));
    await assert.rejects(client.request('/vehicles', { anonymous: true }), error =>
      error instanceof ApiError && error.status === status && error.field === 'hub' && error.details?.code === 'SERVER_CODE');
  });
}
test('native vehicle filters and identifiers use the same live endpoints as web', async context => {
  const { client } = setup();
  const urls: string[] = [];
  context.mock.method(globalThis, 'fetch', async (url: FetchInput) => { urls.push(String(url)); return response({ content: [] }); });
  const api = createVehiclesApi(client);
  await api.listVehicles({ page: 2, size: 12, q: '', state: 'DEPLOYED' });
  await api.getVehicle('BIKE/42');
  assert.equal(urls[0], 'https://api.example.test/api/v1/vehicles?state=DEPLOYED&page=2&size=12');
  assert.equal(urls[1], 'https://api.example.test/api/v1/vehicles/BIKE%2F42');
});
test('staff login resolves the fleet on the server and persists the issued pair', async context => {
  const { client, tokens } = setup();
  const bodies: unknown[] = [];
  context.mock.method(globalThis, 'fetch', async (url: FetchInput, options?: FetchOptions) => {
    bodies.push(JSON.parse(String(options?.body)));
    return String(url).endsWith('/mobilities') ? response({ id: 'fleet-from-server', name: 'Test fleet' })
      : response({ accessToken: 'access', refreshToken: 'refresh', user: { role: 'FLEET_STAFF' } });
  });
  const auth = createAuthApi(client, tokens);
  const fleet = await auth.resolveStaffMobility('staff@example.test', 'test-password');
  await auth.login('staff@example.test', 'test-password', { accountType: 'STAFF', mobilityId: fleet.id });
  assert.deepEqual(bodies[1], { email: 'staff@example.test', password: 'test-password', accountType: 'STAFF', mobilityId: 'fleet-from-server' });
  assert.equal(tokens.getAccessToken(), 'access');
});
test('timeout aborts a hung native request', async context => {
  const { client } = setup();
  context.mock.method(globalThis, 'fetch', async (_url: FetchInput, options?: FetchOptions) => new Promise<Response>((_resolve, reject) => {
    options?.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')));
  }));
  await assert.rejects(client.request('/vehicles', { timeoutMs: 10 }), { name: 'AbortError' });
});
test('a fresh token rejected by the server expires the session once', async context => {
  const { client, tokens } = setup();
  await tokens.setTokens('expired', 'refresh');
  let expired = 0;
  client.setSessionExpiredHandler(() => { expired++; });
  context.mock.method(globalThis, 'fetch', async (url: FetchInput) => String(url).endsWith('/auth/refresh')
    ? response({ accessToken: 'fresh', refreshToken: 'rotated' }) : response({ message: 'Revoked' }, 401));
  await assert.rejects(client.request('/vehicles'), { status: 401 });
  assert.equal(expired, 1);
  assert.equal(tokens.getAccessToken(), null);
});
test('a hung refresh is bounded and cannot leave the screen pending', async context => {
  const { client, tokens } = setup();
  await tokens.setTokens('expired', 'refresh');
  context.mock.timers.enable({ apis: ['setTimeout'] });
  let started!: () => void;
  const refreshing = new Promise<void>(resolve => { started = resolve; });
  context.mock.method(globalThis, 'fetch', async (url: FetchInput, options?: FetchOptions) => {
    if (!String(url).endsWith('/auth/refresh')) return response({ message: 'Expired' }, 401);
    return new Promise<Response>((_resolve, reject) => {
      options?.signal?.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')));
      started();
    });
  });
  const pending = client.request('/vehicles');
  const rejected = assert.rejects(pending, { status: 401 });
  await refreshing;
  context.mock.timers.tick(15_000);
  await rejected;
  assert.equal(tokens.getAccessToken(), null);
});
test('a delayed secure-store clear cannot expire a newly signed-in account', async context => {
  let finish!: () => void;
  let started!: () => void;
  const clearing = new Promise<void>(resolve => { started = resolve; });
  let removals = 0;
  const tokens = createTokenStore({ read: async () => null, write: async () => {}, remove: async () => {
    if (removals++ === 0) { started(); await new Promise<void>(resolve => { finish = resolve; }); }
  } });
  const client = createApiClient({ baseUrl: 'https://api.example.test', tokens });
  let expired = 0;
  client.setSessionExpiredHandler(() => { expired++; });
  context.mock.method(globalThis, 'fetch', async () => response({ message: 'Expired' }, 401));
  const pending = client.request('/vehicles');
  const rejected = assert.rejects(pending, { status: 401 });
  await clearing;
  // Login clears the previous account before committing its new pair.
  const signedOut = tokens.clearTokens();
  const signedIn = tokens.setTokens('other-access', 'other-refresh');
  finish();
  await Promise.all([signedOut, signedIn, rejected]);
  assert.equal(expired, 0);
  assert.equal(tokens.getAccessToken(), 'other-access');
});
test('logout still revokes remotely if local secure storage refuses deletion', async context => {
  const tokens = createTokenStore({ read: async () => null, write: async () => {}, remove: async () => { throw new Error('device storage failed'); } });
  const client = createApiClient({ baseUrl: 'https://api.example.test', tokens });
  let revoked = false;
  context.mock.method(globalThis, 'fetch', async () => { revoked = true; return new Response(null, { status: 204 }); });
  await assert.rejects(createAuthApi(client, tokens).logout('refresh'), /device storage failed/);
  assert.equal(revoked, true);
  assert.equal(tokens.getAccessToken(), null);
});
