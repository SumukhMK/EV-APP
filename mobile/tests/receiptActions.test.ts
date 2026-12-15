import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';
import { shareForCurrentSession } from '../src/rider/receiptLifecycle.ts';
import { receiptOperation, ReceiptOperationError } from '../src/rider/receiptErrors.ts';

const compiled = ts.transpileModule(readFileSync(new URL('../src/rider/receipts.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText;

function setup(options: { canPreview?: boolean; switchDuringRead?: boolean; switchDuringPreviewCheck?: boolean;
  switchDuringFolderPick?: boolean; cancelCode?: string; writeFailure?: boolean } = {}) {
  let version = 1;
  const calls: string[] = [];
  const files: string[] = [];
  class Directory {
    exists = false;
    static async pickDirectoryAsync() {
      calls.push('pick');
      if (options.cancelCode) throw Object.assign(new Error('Picker closed'), { code: options.cancelCode });
      if (options.switchDuringFolderPick) version++;
      return new Directory();
    }
    list() { return files.map(name => ({ name })); }
    create() { calls.push('directory'); }
    createFile(name: string, mimeType: string) {
      assert.equal(mimeType, 'application/pdf');
      calls.push(`save:${name}`);
      files.push(name);
      return new File(name);
    }
  }
  class File {
    name: string;
    constructor(name = 'preview.pdf') { this.name = name; }
    create() { calls.push('file'); }
    delete() { calls.push('delete'); files.splice(files.indexOf(this.name), 1); }
    write(bytes: Uint8Array) {
      if (options.writeFailure) throw new Error('Disk full');
      assert.equal(new TextDecoder().decode(bytes), '%PDF-test');
    }
    async canPreview() {
      if (options.switchDuringPreviewCheck) version++;
      return options.canPreview !== false;
    }
    async preview() { calls.push('preview'); }
  }
  const hosts: Record<string, unknown> = {
    'expo-file-system': { Directory, File, Paths: { cache: '/private' } },
    '../api': { tokens: { currentSessionVersion: () => version }, riderWorkspace: {
      downloadRiderReceipt: async (id: string) => {
        calls.push(id);
        if (options.switchDuringRead) version++;
        return new Blob(['%PDF-test']);
      },
    } },
    './receiptLifecycle': { shareForCurrentSession }, './receiptErrors': { receiptOperation, ReceiptOperationError },
  };
  const exports = {} as { previewReceipt(id: string): Promise<void>; downloadReceipt(id: string, receipt: string): Promise<string | null>; clearReceiptCache(): void };
  runInNewContext(compiled, { exports, Uint8Array, require: (name: string) => {
    if (!(name in hosts)) throw new Error(`Unexpected receipt dependency ${name}`);
    return hosts[name];
  } });
  return { ...exports, calls, files };
}

test('preview opens the authenticated receipt without selecting a save folder', async () => {
  const runtime = setup();
  await runtime.previewReceipt('selected-payment');
  assert.deepEqual(runtime.calls, ['selected-payment', 'directory', 'file', 'preview']);
});
test('download writes validated PDF bytes to a selected folder and reuses that folder without sharing', async () => {
  const runtime = setup();
  assert.equal(await runtime.downloadReceipt('selected-payment', 'RCPT-01'), 'RCPT-01.pdf');
  assert.equal(await runtime.downloadReceipt('other-payment', 'RCPT-02'), 'RCPT-02.pdf');
  assert.deepEqual(runtime.calls, ['selected-payment', 'pick', 'save:RCPT-01.pdf', 'other-payment', 'save:RCPT-02.pdf']);
});
test('repeat downloads preserve existing files with a numbered copy', async () => {
  const runtime = setup();
  await runtime.downloadReceipt('selected-payment', 'RCPT-01');
  assert.equal(await runtime.downloadReceipt('selected-payment', 'RCPT-01'), 'RCPT-01 (2).pdf');
  assert.deepEqual(runtime.files, ['RCPT-01.pdf', 'RCPT-01 (2).pdf']);
});
test('cancelled folder selection saves nothing and does not report success', async () => {
  for (const code of ['ERR_PICKER_CANCELLED', 'ERR_FILE_PICKING_CANCELLED']) {
    const runtime = setup({ cancelCode: code });
    assert.equal(await runtime.downloadReceipt('selected-payment', 'RCPT-01'), null);
    assert.deepEqual(runtime.files, []);
  }
});
test('picker errors are reported instead of being treated as cancellation', async () => {
  const runtime = setup({ cancelCode: 'ERR_PERMISSION_DENIED' });
  await assert.rejects(runtime.downloadReceipt('selected-payment', 'RCPT-01'), cause => cause instanceof ReceiptOperationError && cause.stage === 'destination');
});
test('a failed write removes the incomplete file and requires selecting a folder again', async () => {
  const runtime = setup({ writeFailure: true });
  for (let attempt = 0; attempt < 2; attempt++) {
    await assert.rejects(runtime.downloadReceipt('selected-payment', 'RCPT-01'), cause => cause instanceof ReceiptOperationError && cause.stage === 'storage');
  }
  assert.deepEqual(runtime.files, []);
  assert.equal(runtime.calls.filter(call => call === 'pick').length, 2);
});
test('session teardown forgets the selected destination while leaving exported copies intact', async () => {
  const runtime = setup();
  await runtime.downloadReceipt('selected-payment', 'RCPT-01');
  runtime.clearReceiptCache();
  await runtime.downloadReceipt('selected-payment', 'RCPT-01');
  assert.equal(runtime.calls.filter(call => call === 'pick').length, 2);
  assert.deepEqual(runtime.files, ['RCPT-01.pdf', 'RCPT-01 (2).pdf']);
});
test('an account change during download or folder selection prevents saving', async () => {
  for (const options of [{ switchDuringRead: true }, { switchDuringFolderPick: true }]) {
    const runtime = setup(options);
    await assert.rejects(runtime.downloadReceipt('selected-payment', 'RCPT-01'));
    assert.deepEqual(runtime.files, []);
  }
});
test('missing PDF viewers give a preview error and leave Download available', async () => {
  const runtime = setup({ canPreview: false });
  await assert.rejects(runtime.previewReceipt('selected-payment'), cause => cause instanceof ReceiptOperationError && cause.stage === 'preview');
  await runtime.downloadReceipt('selected-payment', 'RCPT-01');
  assert.ok(!runtime.calls.includes('preview'));
  assert.deepEqual(runtime.files, ['RCPT-01.pdf']);
});
test('an account change during the viewer capability check prevents preview', async () => {
  const runtime = setup({ switchDuringPreviewCheck: true });
  await assert.rejects(runtime.previewReceipt('selected-payment'), /session changed/);
  assert.ok(!runtime.calls.includes('preview'));
});
