import { test } from 'node:test';
import assert from 'node:assert/strict';
import { openVehicleTicket, requestBlockedReason, requestKind, requestService } from '../src/rider/serviceAvailability.ts';

const ticket = { id: 'J01', vehicle: 'BIKE-01', issue: 'Test issue', status: 'OPEN', opened: '2026-12-15T08:00:00Z', closed: null };
const data = { rider: { currentVehicleId: 'BIKE-01' }, tickets: [ticket] };
test('both blocked request actions notify on every tap without opening a form, then navigate after closure', () => {
  for (const kind of ['SERVICE', 'RSA'] as const) {
    const notifications: string[] = [];
    const routes: string[] = [];
    const notify = (message: string) => { notifications.push(message); };
    const navigate = (route: string) => { routes.push(route); };
    assert.deepEqual(notifications, []);
    for (const status of ['OPEN', 'IN_PROGRESS', 'QC_PENDING', 'UNKNOWN_NEW_STATUS']) {
      requestService({ ...data, tickets: [{ ...ticket, status }] }, kind, notify, navigate);
    }
    assert.equal(notifications.length, 4);
    for (const message of notifications) assert.match(message, /J01.*still open.*clears and closes/);
    assert.deepEqual(routes, []);
    requestService({ ...data, tickets: [{ ...ticket, status: 'CLOSED' }] }, kind, notify, navigate);
    assert.deepEqual(routes, [kind]);
    assert.equal(notifications.length, 4);
  }
});
test('requests without an assignment explain the block on tap without navigating', () => {
  let message = '';
  requestService({ ...data, rider: { currentVehicleId: null } }, 'RSA', value => { message = value; },
    () => assert.fail('An unassigned rider must not open the request form'));
  assert.match(message, /vehicle is assigned/);
});
test('RSA and service stay blocked through open and in-progress jobs until the server closes them', () => {
  for (const status of ['OPEN', 'IN_PROGRESS', 'QC_PENDING', 'UNKNOWN_NEW_STATUS']) {
    const current = { ...data, tickets: [{ ...ticket, status }] };
    assert.equal(openVehicleTicket(current)?.id, 'J01');
    assert.match(requestBlockedReason(current) ?? '', /J01.*still open/);
  }
  const cleared = { ...data, tickets: [{ ...ticket, status: 'CLOSED', closed: '2026-12-15T09:00:00Z' }] };
  assert.equal(openVehicleTicket(cleared), undefined);
  assert.equal(requestBlockedReason(cleared), null);
});
test('historic jobs for another bike do not block the current assignment; missing assignments explain availability', () => {
  assert.equal(requestBlockedReason({ ...data, tickets: [{ ...ticket, vehicle: 'OTHER-BIKE' }] }), null);
  assert.match(requestBlockedReason({ ...data, rider: { currentVehicleId: null } }) ?? '', /vehicle is assigned/);
  assert.equal(requestBlockedReason({ ...data, tickets: [] }), null);
});
test('RSA route parameters retain the required-location request kind and malformed routes cannot default to SERVICE', () => {
  assert.equal(requestKind('RSA'), 'RSA');
  assert.equal(requestKind(['RSA']), 'RSA');
  assert.equal(requestKind('SERVICE'), 'SERVICE');
  for (const kind of [undefined, '', 'rsa', 'OTHER', ['RSA', 'SERVICE'], []]) assert.equal(requestKind(kind), null);
});
