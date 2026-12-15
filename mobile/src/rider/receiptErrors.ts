import { ApiError } from '@fleetech/shared/api/client';

const receiptMessages = {
  download: 'The receipt could not be downloaded as a PDF. Check your connection and try again.',
  storage: 'The receipt could not be saved on this device. Check available storage and try again.',
  destination: 'The receipt folder could not be opened. Select Download to choose a folder again.',
  preview: 'This receipt could not be previewed. Check that a PDF viewer is available on your phone, or use Download to save it.',
} as const;
export class ReceiptOperationError extends Error {
  readonly stage: keyof typeof receiptMessages;
  constructor(stage: keyof typeof receiptMessages, cause?: unknown) {
    super(receiptMessages[stage], { cause }); this.name = 'ReceiptOperationError'; this.stage = stage;
  }
}
export async function receiptOperation<T>(stage: keyof typeof receiptMessages, operation: () => T | Promise<T>): Promise<T> {
  try { return await operation(); } catch (cause) {
    if (cause instanceof ApiError || cause instanceof ReceiptOperationError) throw cause;
    throw new ReceiptOperationError(stage, cause);
  }
}
