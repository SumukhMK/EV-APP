import { Directory, File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import { riderWorkspace, tokens } from '../api';
import { shareForCurrentSession } from './receiptLifecycle';

function receiptDirectory() { return new Directory(Paths.cache, 'rider-receipts'); }
export function clearReceiptCache() {
  const directory = receiptDirectory();
  if (directory.exists) directory.delete();
}
export async function shareReceipt(paymentId: string) {
  await shareForCurrentSession({ currentVersion: tokens.currentSessionVersion,
    read: async () => {
      if (!await Sharing.isAvailableAsync()) throw new Error('File sharing is unavailable on this device.');
      const pdf = await riderWorkspace.downloadRiderReceipt(paymentId);
      return new Uint8Array(await pdf.arrayBuffer());
    },
    share: async bytes => {
      const directory = receiptDirectory();
      directory.create({ intermediates: true, idempotent: true });
      const file = new File(directory, `receipt-${paymentId.replace(/[^a-zA-Z0-9_-]/g, '_')}.pdf`);
      file.create({ overwrite: true });
      file.write(bytes);
      // Receivers may read after the chooser closes. Session teardown removes
      // the private cache, rather than deleting a file while it is opening.
      await Sharing.shareAsync(file.uri, { mimeType: 'application/pdf', UTI: 'com.adobe.pdf', dialogTitle: 'Save or share receipt' });
    },
  });
}
