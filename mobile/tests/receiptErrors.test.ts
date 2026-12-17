import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ApiError } from '../../packages/shared/src/api/client.ts';
import { receiptOperation, ReceiptOperationError } from '../src/rider/receiptErrors.ts';

test('receipt errors identify failed download, device storage and sharing instead of hiding every cause', async () => {
  for (const stage of ['destination', 'download', 'storage', 'preview'] as const) {
    const native = new Error('Native internal details');
    await assert.rejects(receiptOperation(stage, () => { throw native; }), (cause: unknown) => {
      assert.ok(cause instanceof ReceiptOperationError);
      assert.equal(cause.stage, stage); assert.equal(cause.cause, native);
      assert.doesNotMatch(cause.message, /Native internal details/);
      return true;
    });
  }
});
test('native receipt operations preserve authentication and backend field errors', async () => {
  const failure = new ApiError('This receipt is unavailable', 403);
  await assert.rejects(receiptOperation('download', async () => { throw failure; }), cause => cause === failure);
});
