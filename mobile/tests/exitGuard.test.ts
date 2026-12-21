import { test } from 'node:test';
import assert from 'node:assert/strict';
import { EXIT_WINDOW_MS, createExitGuard } from '../src/navigation/exitGuard.ts';

test('the first back press only shows the hint', () => {
  const guard = createExitGuard(() => 0);
  assert.equal(guard.press(), 'hint');
});
test('a second press inside the window exits', () => {
  let now = 0;
  const guard = createExitGuard(() => now);
  guard.press();
  now += EXIT_WINDOW_MS - 1;
  assert.equal(guard.press(), 'exit');
});
test('a second press after the window shows the hint again', () => {
  let now = 0;
  const guard = createExitGuard(() => now);
  guard.press();
  now += EXIT_WINDOW_MS + 1;
  assert.equal(guard.press(), 'hint');
});
test('after exiting, the next press starts over', () => {
  let now = 0;
  const guard = createExitGuard(() => now);
  guard.press(); guard.press();
  assert.equal(guard.press(), 'hint');
});
