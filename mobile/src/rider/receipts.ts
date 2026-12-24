import { Platform } from 'react-native';
import * as SecureStore from 'expo-secure-store';
import { Directory, File, Paths } from 'expo-file-system';
import { riderWorkspace, tokens } from '../api';
import { shareForCurrentSession } from './receiptLifecycle';
import { createReceiptCache } from './receiptCache';
import { receiptOperation } from './receiptErrors';

function receiptDirectory() { return new Directory(Paths.cache, 'rider-receipts-v2'); }
const cache = createReceiptCache(tokens.currentSessionVersion, async (paymentId: string) => {
  const version = tokens.currentSessionVersion();
  const bytes = await receiptOperation('download', async () => {
    const pdf = await riderWorkspace.downloadRiderReceipt(paymentId);
    const data = new Uint8Array(await pdf.arrayBuffer());
    return data;
  });
  if (tokens.currentSessionVersion() !== version) throw new Error('Your session changed. Select the receipt again.');
  return receiptOperation('storage', () => {
    const directory = receiptDirectory();
    directory.create({ intermediates: true, idempotent: true });
    const file = new File(directory, `receipt-${paymentId.replace(/[^a-zA-Z0-9_-]/g, '_')}.pdf`);
    file.create({ overwrite: true });
    try { file.write(bytes); }
    catch (cause) {
      try { file.delete(); }
      catch (cleanup) { throw new AggregateError([cause, cleanup], 'Could not clear incomplete receipt.'); }
      throw cause;
    }
    return file;
  });
});
export async function getReceiptFile(paymentId: string): Promise<File> {
  const file = await cache.get(paymentId);
  if (file.exists) return file;
  cache.clear();
  return cache.get(paymentId);
}
let downloadDirectory: Directory | null = null;
let folderKey: string | null = null;

export function setReceiptOwner(userId: string) {
  folderKey = Platform.OS === 'android' ? 'fleetech.receipts.' + userId : null;
}

export async function prepareReceiptFolder() {
  if (folderKey) await selectDownloadDirectory();
}

let directorySelection: Promise<Directory | null> | null = null;

async function selectDownloadDirectory(): Promise<Directory | null> {
  if (downloadDirectory?.exists) return downloadDirectory;
  if (directorySelection) return directorySelection;
  const version = tokens.currentSessionVersion();
  const selection = (async () => {
    const key = folderKey;
    if (key) {
      const uri = await SecureStore.getItemAsync(key);
      if (tokens.currentSessionVersion() !== version) throw new Error('Your session changed. Select the receipt again.');
      if (uri) {
        const previous = new Directory(uri);
        if (previous.exists) {
          downloadDirectory = previous;
          return previous;
        }
        await SecureStore.deleteItemAsync(key);
      }
    }
    if (tokens.currentSessionVersion() !== version) throw new Error('Your session changed. Select the receipt again.');
    let directory: Directory;
    try { directory = await Directory.pickDirectoryAsync(); }
    catch (cause) {
      const code = cause && typeof cause === 'object' && 'code' in cause ? cause.code : undefined;
      if (code === 'ERR_PICKER_CANCELLED' || code === 'ERR_FILE_PICKING_CANCELLED') return null;
      throw cause;
    }
    if (tokens.currentSessionVersion() !== version) throw new Error('Your session changed. Select the receipt again.');
    if (key) await SecureStore.setItemAsync(key, directory.uri);
    if (tokens.currentSessionVersion() !== version) throw new Error('Your session changed. Select the receipt again.');
    downloadDirectory = directory;
    return directory;
  })();
  directorySelection = selection;
  try { return await selection; }
  finally { if (directorySelection === selection) directorySelection = null; }
}
export function clearReceiptCache() {
  cache.clear();
  folderKey = null;
  downloadDirectory = null;
  directorySelection = null;
  const directory = receiptDirectory();
  if (directory.exists) directory.delete();
  const legacy = new Directory(Paths.cache, 'rider-receipts');
  if (legacy.exists) legacy.delete();
}
export async function downloadReceipt(paymentId: string, receiptNumber: string): Promise<string | null> {
  const version = tokens.currentSessionVersion();
  let savedName: string | null = null;
  await shareForCurrentSession({ currentVersion: tokens.currentSessionVersion,
    read: async () => (await getReceiptFile(paymentId)).bytes(),
    share: async bytes => {
      const destination = await receiptOperation('destination', selectDownloadDirectory);
      if (!destination) return;
      if (tokens.currentSessionVersion() !== version) throw new Error('Your session changed. Select the receipt again.');
      const stem = (receiptNumber || paymentId).replace(/[^a-zA-Z0-9_-]/g, '_');
      await receiptOperation('storage', () => {
        try {
          const names = new Set(destination.list().map(entry => entry.name));
          let name = `${stem}.pdf`;
          for (let copy = 2; names.has(name); copy++) name = `${stem} (${copy}).pdf`;
          const file = destination.createFile(name, 'application/pdf');
          try { file.write(bytes); }
          catch (cause) {
            try { file.delete(); }
            catch (cleanup) { throw new AggregateError([cause, cleanup], 'Could not save or remove the incomplete receipt.'); }
            throw cause;
          }
          savedName = file.name;
        } catch (cause) { downloadDirectory = null; throw cause; }
      });

    },
  });
  return savedName;
}
