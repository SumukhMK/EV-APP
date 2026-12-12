import { test } from 'node:test';
import assert from 'node:assert/strict';
import { vehicleListLink } from '../src/navigation/vehicles.ts';

test('dashboard filters preserve Expo Router navigation state', () => {
  for (const state of ['DEPLOYED', 'READY_TO_DEPLOY', 'UNDER_REPAIR', 'QC_PENDING', 'RECOVERY'] as const) {
    const link = vehicleListLink(state);
    assert.equal(link.params.vehicleState, state);
    for (const reserved of ['screen', 'params', 'initial', 'state']) {
      assert.equal(Object.hasOwn(link.params, reserved), false, `${reserved} would overwrite router state`);
    }
  }
  assert.deepEqual(vehicleListLink().params, {});
});
