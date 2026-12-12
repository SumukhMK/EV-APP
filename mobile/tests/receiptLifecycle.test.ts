import { test } from 'node:test';
import assert from 'node:assert/strict';
import { clearPrivateSession, shareForCurrentSession } from '../src/rider/receiptLifecycle.ts';

test('a receipt finishing after logout cannot be cached or shared by the next rider', async () => {
  let version = 1;
  let complete!: (data: Uint8Array) => void;
  let shared = false;
  const pending = shareForCurrentSession({ currentVersion: () => version,
    read: () => new Promise<Uint8Array>(resolve => { complete = resolve; }),
    share: async () => { shared = true; },
  });
  const rejected = assert.rejects(pending, /session changed/);
  version++;
  complete(new Uint8Array([37, 80, 68, 70, 45]));
  await rejected;
  assert.equal(shared, false);
});
test('the current rider can share the validated bytes once', async () => {
  const bytes = new Uint8Array([37, 80, 68, 70, 45]);
  let shares = 0;
  await shareForCurrentSession({ currentVersion: () => 1, read: async () => bytes,
    share: async value => { assert.equal(value, bytes); shares++; },
  });
  assert.equal(shares, 1);
});

test('failed secure-storage cleanup still removes private receipts and reports failure', async () => {
  let cleared = false;
  await assert.rejects(clearPrivateSession(async () => { throw new Error('Storage unavailable'); },
    () => { cleared = true; }), AggregateError);
  assert.equal(cleared, true);
});

test('failed receipt cleanup still ends the login and reports failure', async () => {
  let loggedOut = false;
  await assert.rejects(clearPrivateSession(async () => { loggedOut = true; },
    () => { throw new Error('Cache unavailable'); }), AggregateError);
  assert.equal(loggedOut, true);
});
