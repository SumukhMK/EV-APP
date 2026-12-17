import { Directory, File, Paths } from 'expo-file-system';
import { riderWorkspace, tokens } from '../api';
import { shareForCurrentSession } from './receiptLifecycle';
import { receiptOperation, ReceiptOperationError } from './receiptErrors';

function receiptDirectory() { return new Directory(Paths.cache, 'rider-receipts'); }
let downloadDirectory: Directory | null = null;
let directorySelection: Promise<Directory | null> | null = null;

async function selectDownloadDirectory(): Promise<Directory | null> {
  if (downloadDirectory) return downloadDirectory;
  if (directorySelection) return directorySelection;
  const version = tokens.currentSessionVersion();
  const selection = (async () => {
    let directory: Directory;
    try { directory = await Directory.pickDirectoryAsync(); }
    catch (cause) {
      const code = cause && typeof cause === 'object' && 'code' in cause ? cause.code : undefined;
      if (code === 'ERR_PICKER_CANCELLED' || code === 'ERR_FILE_PICKING_CANCELLED') return null;
      throw cause;
    }
    if (tokens.currentSessionVersion() !== version) throw new Error('Your session changed. Select the receipt again.');
    downloadDirectory = directory;
    return directory;
  })();
  directorySelection = selection;
  try { return await selection; }
  finally { if (directorySelection === selection) directorySelection = null; }
}
export function clearReceiptCache() {
  downloadDirectory = null;
  directorySelection = null;
  const directory = receiptDirectory();
  if (directory.exists) directory.delete();
}
export function downloadReceipt(paymentId: string, receiptNumber: string) { return presentReceipt(paymentId, 'download', receiptNumber); }
export async function previewReceipt(paymentId: string) { await presentReceipt(paymentId, 'preview'); }

async function presentReceipt(paymentId: string, action: 'preview' | 'download', receiptNumber?: string): Promise<string | null> {
  const version = tokens.currentSessionVersion();
  let savedName: string | null = null;
  await shareForCurrentSession({ currentVersion: tokens.currentSessionVersion,
    read: async () => {
      return receiptOperation('download', async () => {
        const pdf = await riderWorkspace.downloadRiderReceipt(paymentId);
        return new Uint8Array(await pdf.arrayBuffer());
      });
    },
    share: async bytes => {
      if (action === 'download') {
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
        return;
      }
      const file = await receiptOperation('storage', () => {
        const directory = receiptDirectory();
        directory.create({ intermediates: true, idempotent: true });
        const receipt = new File(directory, `receipt-${paymentId.replace(/[^a-zA-Z0-9_-]/g, '_')}.pdf`);
        receipt.create({ overwrite: true });
        receipt.write(bytes);
        return receipt;
      });
      if (action === 'preview' && !await receiptOperation('preview', () => file.canPreview({ mimeType: 'application/pdf' }))) {
        throw new ReceiptOperationError('preview');
      }
      if (tokens.currentSessionVersion() !== version) {
        throw new Error('Your session changed. Select the receipt again.');
      }
      // Viewers may read after the preview opens. Session teardown removes
      // the private cache, rather than deleting a file while it is opening.
      await receiptOperation('preview', () => file.preview({ mimeType: 'application/pdf', title: 'Payment receipt' }));
    },
  });
  return savedName;
}
