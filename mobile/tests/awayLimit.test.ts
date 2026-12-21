import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AWAY_LIMIT_MS, createAwayTracker } from '../src/session/awayLimit.ts';

function memory(initial: string | null = null) {
  let value = initial;
  return { read: async () => value, write: async (next: string) => { value = next; }, remove: async () => { value = null; }, peek: () => value };
}

test('returning within the limit keeps the session', async () => {
  let now = 1_000_000;
  const tracker = createAwayTracker(memory(), () => now);
  await tracker.markSeen();
  now += AWAY_LIMIT_MS;
  assert.equal(await tracker.hasExpired(), false);
});
test('returning after more than fifteen minutes away ends the session', async () => {
  let now = 1_000_000;
  const tracker = createAwayTracker(memory(), () => now);
  await tracker.markSeen();
  now += AWAY_LIMIT_MS + 1;
  assert.equal(await tracker.hasExpired(), true);
});
test('a saved session with no stamp, a corrupt stamp, or a cleared stamp is expired', async () => {
  assert.equal(await createAwayTracker(memory()).hasExpired(), true);
  assert.equal(await createAwayTracker(memory('not-a-time')).hasExpired(), true);
  const storage = memory();
  const tracker = createAwayTracker(storage);
  await tracker.markSeen();
  await tracker.clear();
  assert.equal(storage.peek(), null);
  assert.equal(await tracker.hasExpired(), true);
});
test('a clock moved far backwards cannot extend the session', async () => {
  let now = 10_000_000;
  const tracker = createAwayTracker(memory(), () => now);
  await tracker.markSeen();
  now -= 5 * 60_000;
  assert.equal(await tracker.hasExpired(), true);
});
