import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createTokenStore } from '../src/session/tokenStore.ts';

test('restores a pair from secure storage without changing the session generation', async () => {
  const store = createTokenStore({ read: async () => JSON.stringify({ accessToken: 'access', refreshToken: 'refresh' }), write: async () => {}, remove: async () => {} });
  await store.hydrate();
  assert.equal(store.getAccessToken(), 'access');
  assert.equal(store.getRefreshToken(), 'refresh');
  assert.equal(store.currentSessionVersion(), 0);
});
test('a late restore cannot revive a signed-out account', async () => {
  let finish!: (value: string) => void;
  const store = createTokenStore({ read: () => new Promise(resolve => { finish = resolve; }), write: async () => {}, remove: async () => {} });
  const restore = store.hydrate();
  await store.clearTokens();
  finish(JSON.stringify({ accessToken: 'old', refreshToken: 'old-refresh' }));
  await restore;
  assert.equal(store.getAccessToken(), null);
});
test('logout is persisted after a slow rotating-token save', async () => {
  let finish!: () => void;
  const operations: string[] = [];
  const store = createTokenStore({ read: async () => null, write: async () => {
    operations.push('write');
    await new Promise<void>(resolve => { finish = resolve; });
  }, remove: async () => { operations.push('remove'); } });
  const saving = store.setTokens('new-access', 'new-refresh');
  await Promise.resolve();
  const clearing = store.clearTokens();
  assert.equal(store.getAccessToken(), null);
  finish();
  await Promise.all([saving, clearing]);
  assert.deepEqual(operations, ['write', 'remove']);
  assert.equal(store.getRefreshToken(), null);
});
test('failed secure-store saves are reported and cannot leave an active memory session', async () => {
  let removed = false;
  const store = createTokenStore({ read: async () => null, write: async () => { throw new Error('storage unavailable'); }, remove: async () => { removed = true; } });
  await assert.rejects(store.setTokens('access', 'refresh'), /storage unavailable/);
  assert.equal(store.getAccessToken(), null);
  await store.clearTokens();
  assert.equal(removed, true);
});
test('corrupt stored sessions are reported without trusting their contents', async () => {
  const store = createTokenStore({ read: async () => '{"accessToken":42}', write: async () => {}, remove: async () => {} });
  await assert.rejects(store.hydrate(), /invalid/);
  assert.equal(store.getAccessToken(), null);
});
