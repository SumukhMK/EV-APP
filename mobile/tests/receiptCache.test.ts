import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createReceiptCache } from '../src/rider/receiptCache.ts';

test('preview, download and concurrent requests reuse one receipt', async () => {
  let reads = 0;
  const pdf = new Uint8Array([37, 80, 68, 70, 45]);
  const cache = createReceiptCache(() => 1, async () => { reads++; return pdf; });
  const [preview, download] = await Promise.all([cache.get('payment'), cache.get('payment')]);
  assert.equal(preview, pdf);
  assert.equal(download, pdf);
  assert.equal(await cache.get('payment'), pdf);
  assert.equal(reads, 1);
});
test('failed fetches can be retried and clearing removes cached receipts', async () => {
  let reads = 0;
  const cache = createReceiptCache(() => 1, async () => {
    if (++reads === 1) throw new Error('offline');
    return reads;
  });
  await assert.rejects(cache.get('payment'), /offline/);
  assert.equal(await cache.get('payment'), 2);
  cache.clear();
  assert.equal(await cache.get('payment'), 3);
});
test('an account change rejects an old response and uses a new cache entry', async () => {
  let version = 1;
  let finish!: (value: string) => void;
  const cache = createReceiptCache(() => version, () => new Promise<string>(resolve => { finish = resolve; }));
  const old = cache.get('payment');
  const rejected = assert.rejects(old, /session changed/);
  version++;
  cache.clear();
  finish('old rider receipt');
  await rejected;
  const next = cache.get('payment');
  finish('new rider receipt');
  assert.equal(await next, 'new rider receipt');
});
