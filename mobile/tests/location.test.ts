import { test } from 'node:test';
import assert from 'node:assert/strict';
import { canApplyLocation, currentLocation, LocationFailure, type LocationPort } from '../src/location/locationRequest.ts';
import { riderRequestSchema } from '../../packages/shared/src/schemas/riderRequest.ts';

const port = (): LocationPort => ({ requestPermission: async () => ({ granted: true, canAskAgain: true }),
  reverseGeocode: async () => [{ formattedAddress: '12 Main Road, Bengaluru, Karnataka 560001' }],
  servicesEnabled: async () => true, position: async () => ({ latitude: 12.9716, longitude: 77.5946, accuracy: 9.1 }) });
test('one foreground GPS fix fills an editable address within the server location field limit', async () => {
  const point = await currentLocation(port());
  assert.equal(point.text, '12 Main Road, Bengaluru, Karnataka 560001');
  assert.equal(point.accuracy, 10);
  assert.ok(point.text.length <= 100);
  assert.equal(riderRequestSchema.parse({ type: 'RSA', damage: 'NONE', issue: 'Flat tyre', location: point.text }).location, point.text);
});
test('formats street fields, respects the address limit and rejects empty geocoding results', async () => {
  const result = await currentLocation({ ...port(), reverseGeocode: async () => [
    { streetNumber: '42', street: 'East Road', city: 'Bengaluru', region: 'Karnataka' },
  ] });
  assert.equal(result.text, '42 East Road, Bengaluru, Karnataka');
  const long = await currentLocation({ ...port(), reverseGeocode: async () => [{ formattedAddress: 'East Road, '.repeat(15) }] });
  assert.ok(long.text.length <= 100);
  await assert.rejects(currentLocation({ ...port(), reverseGeocode: async () => [] }), /No address/);
});
test('denied and permanently blocked permissions never read coordinates', async () => {
  for (const canAskAgain of [true, false]) {
    let reads = 0;
    await assert.rejects(currentLocation({ ...port(), requestPermission: async () => ({ granted: false, canAskAgain }),
      position: async () => { reads++; return { latitude: 0, longitude: 0, accuracy: 0 }; } }),
    (cause: unknown) => cause instanceof LocationFailure && cause.code === (canAskAgain ? 'DENIED' : 'BLOCKED'));
    assert.equal(reads, 0);
  }
});
test('disabled GPS, unavailable providers and invalid coordinates preserve manual entry as the alternative', async () => {
  await assert.rejects(currentLocation({ ...port(), servicesEnabled: async () => false }), /services are off/);
  await assert.rejects(currentLocation({ ...port(), position: async () => { throw new Error('Provider failed'); } }), /enter your location manually/);
  for (const latitude of [NaN, Infinity, 91]) await assert.rejects(currentLocation({ ...port(), position: async () => ({ latitude, longitude: 0, accuracy: null }) }), /invalid location/);
});
test('GPS acquisition times out visibly and a late fix cannot produce a successful result', async context => {
  context.mock.timers.enable({ apis: ['setTimeout'] });
  let complete!: (point: { latitude: number; longitude: number; accuracy: number | null }) => void;
  const pending = currentLocation({ ...port(), position: () => new Promise(resolve => { complete = resolve; }) });
  const rejected = assert.rejects(pending, (cause: unknown) => cause instanceof LocationFailure && cause.code === 'TIMEOUT');
  await Promise.resolve(); await Promise.resolve(); await Promise.resolve();
  context.mock.timers.tick(30_000);
  await rejected;
  complete({ latitude: 0, longitude: 0, accuracy: null });
});
test('a GPS result cannot overwrite edits or fill a previous rider or unmounted draft', () => {
  const start = { session: 1, text: 'North gate' };
  assert.equal(canApplyLocation(start, { ...start, mounted: true }), true);
  assert.equal(canApplyLocation(start, { session: 1, text: 'South gate', mounted: true }), false);
  assert.equal(canApplyLocation(start, { session: 2, text: start.text, mounted: true }), false);
  assert.equal(canApplyLocation(start, { ...start, mounted: false }), false);
});
