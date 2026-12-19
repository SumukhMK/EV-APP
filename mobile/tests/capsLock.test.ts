import { test } from 'node:test';
import assert from 'node:assert/strict';
import { capsLockLikely } from '../src/components/capsLock.ts';

test('several letters, all capitals, suggest Caps Lock is on', () => {
  assert.equal(capsLockLikely('PASSWORD'), true);
  assert.equal(capsLockLikely('RIDER@FLEET.IN'), true);
  assert.equal(capsLockLikely('AB12C'), true);
});
test('mixed or lower case, short input, and caseless text never trigger the hint', () => {
  assert.equal(capsLockLikely('Password1'), false);
  assert.equal(capsLockLikely('rider@fleet.in'), false);
  assert.equal(capsLockLikely('AB'), false);
  assert.equal(capsLockLikely('12345678'), false);
  assert.equal(capsLockLikely('बेंगलुरु'), false);
  assert.equal(capsLockLikely(''), false);
});
