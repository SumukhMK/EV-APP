import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import ts from 'typescript';
import { createReceiptCache } from '../src/rider/receiptCache.ts';
import { shareForCurrentSession } from '../src/rider/receiptLifecycle.ts';
import { receiptOperation, ReceiptOperationError } from '../src/rider/receiptErrors.ts';

const compiled = ts.transpileModule(readFileSync(new URL('../src/rider/receipts.ts', import.meta.url), 'utf8'),
  { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText;

function setup(options: { switchDuringRead?: boolean;
  switchDuringFolderPick?: boolean; cancelCode?: string; writeFailure?: boolean } = {}) {
  let version = 1;
  const calls: string[] = [];
  const files: string[] = [];
  const folders = new Map<string, string>();
  class Directory {
    uri: string;
    constructor(uri = 'content://receipts') { this.uri = uri; }
    get exists() { return this.uri.startsWith('content:'); }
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
    exists = true;
    name: string;
    constructor(...parts: unknown[]) { this.name = String(parts.at(-1)); }
    async bytes() { return new TextEncoder().encode('%PDF-test'); }
    create() { calls.push('file'); }
    delete() { calls.push('delete'); files.splice(files.indexOf(this.name), 1); }
    write(bytes: Uint8Array) {
      if (options.writeFailure && files.includes(this.name)) throw new Error('Disk full');
      assert.equal(new TextDecoder().decode(bytes), '%PDF-test');
    }

  }
  const hosts: Record<string, unknown> = {
    'react-native': { Platform: { OS: 'android' } },
    'expo-secure-store': {
      getItemAsync: async (key: string) => folders.get(key),
      setItemAsync: async (key: string, uri: string) => folders.set(key, uri),
      deleteItemAsync: async (key: string) => folders.delete(key),
    },
    'expo-file-system': { Directory, File, Paths: { cache: '/private' } },
    '../api': { tokens: { currentSessionVersion: () => version }, riderWorkspace: {
      downloadRiderReceipt: async (id: string) => {
        calls.push(id);
        if (options.switchDuringRead) version++;
        return new Blob(['%PDF-test']);
      },
    } },
    './receiptCache': { createReceiptCache },
    './receiptLifecycle': { shareForCurrentSession }, './receiptErrors': { receiptOperation, ReceiptOperationError },
  };
  const exports = {} as { setReceiptOwner(id: string): void; prepareReceiptFolder(): Promise<void>; getReceiptFile(id: string): Promise<{ exists: boolean }>; downloadReceipt(id: string, receipt: string): Promise<string | null>; clearReceiptCache(): void };
  runInNewContext(compiled, { exports, Uint8Array, require: (name: string) => {
    if (!(name in hosts)) throw new Error(`Unexpected receipt dependency ${name}`);
    return hosts[name];
  } });
  return { ...exports, calls, files };
}

test('a folder granted at login survives relaunch and is scoped to the rider', async () => {
  const runtime = setup();
  runtime.setReceiptOwner('first');
  await runtime.prepareReceiptFolder();
  assert.deepEqual(runtime.calls, ['pick']);
  await runtime.downloadReceipt('p1', 'RCPT-01');
  runtime.clearReceiptCache();
  runtime.setReceiptOwner('first');
  await runtime.prepareReceiptFolder();
  await runtime.downloadReceipt('p2', 'RCPT-02');
  assert.equal(runtime.calls.filter(call => call === 'pick').length, 1);
  runtime.clearReceiptCache();
  runtime.setReceiptOwner('second');
  await runtime.prepareReceiptFolder();
  assert.equal(runtime.calls.filter(call => call === 'pick').length, 2);
});

test('preview returns the authenticated private PDF without opening an external viewer', async () => {
  const runtime = setup();
  await runtime.getReceiptFile('selected-payment');
  assert.deepEqual(runtime.calls, ['selected-payment', 'directory', 'file']);
});
test('download writes validated PDF bytes to a selected folder and reuses that folder without sharing', async () => {
  const runtime = setup();
  assert.equal(await runtime.downloadReceipt('selected-payment', 'RCPT-01'), 'RCPT-01.pdf');
  assert.equal(await runtime.downloadReceipt('other-payment', 'RCPT-02'), 'RCPT-02.pdf');
  assert.deepEqual(runtime.calls, ['selected-payment', 'directory', 'file', 'pick', 'save:RCPT-01.pdf', 'other-payment', 'directory', 'file', 'save:RCPT-02.pdf']);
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
test('preview then download reuses the identical PDF without another API request', async () => {
  const runtime = setup();
  await runtime.getReceiptFile('selected-payment');
  await runtime.downloadReceipt('selected-payment', 'RCPT-01');
  assert.equal(runtime.calls.filter(call => call === 'selected-payment').length, 1);
  assert.ok(!runtime.calls.includes('preview'));
  assert.deepEqual(runtime.files, ['RCPT-01.pdf']);
});

test('OS cache eviction retrieves the server snapshot again', async () => {
  const runtime = setup();
  const first = await runtime.getReceiptFile('selected-payment');
  first.exists = false;
  const restored = await runtime.getReceiptFile('selected-payment');
  assert.notEqual(restored, first);
  assert.equal(runtime.calls.filter(call => call === 'selected-payment').length, 2);
});
