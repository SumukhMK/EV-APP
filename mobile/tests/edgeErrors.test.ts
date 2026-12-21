import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createApiClient } from '../../packages/shared/src/api/client.ts';
import { failureMessage } from '../../packages/shared/src/api/failure.ts';
import { createTokenStore } from '../src/session/tokenStore.ts';

function client() {
  const tokens = createTokenStore({ read: async () => null, write: async () => {}, remove: async () => {} });
  return createApiClient({ baseUrl: 'https://api.example.test/api/v1/', tokens });
}

async function messageFor(context: { mock: { method: Function } }, status: number, body = 'rate limited') {
  context.mock.method(globalThis, 'fetch', async () => new Response(body, { status }));
  try {
    await client().request('/auth/login', { method: 'POST', body: '{}' });
  } catch (error) {
    return failureMessage(error);
  }
  assert.fail('expected the request to fail');
}

test('a 429 from the host explains itself instead of printing the status', async context => {
  const message = await messageFor(context, 429);
  assert.match(message, /Too many requests/);
  assert.doesNotMatch(message, /\(429\)/);
});

test('a gateway error while the server wakes says so', async context => {
  assert.match(await messageFor(context, 503, '<html>'), /starting up/);
});

test('the backend message still wins when it sends one', async context => {
  context.mock.method(globalThis, 'fetch', async () =>
    new Response(JSON.stringify({ message: 'Invalid email or password', status: 401 }), { status: 401, headers: { 'Content-Type': 'application/json' } }));
  await assert.rejects(client().request('/auth/login', { method: 'POST', body: '{}' }), (error: unknown) =>
    failureMessage(error) === 'Invalid email or password');
});
