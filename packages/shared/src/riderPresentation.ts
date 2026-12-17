import type { RiderWorkspaceData } from './api/riderWorkspace';

type RiderPayment = RiderWorkspaceData['payments'][number];
const reversed = (payment: RiderPayment) => payment.reversed || payment.kind === 'REVERSAL';
export const readableRiderState = (value: string) => value.toLowerCase().replaceAll('_', ' ').replace(/^./, c => c.toUpperCase());
export function canDownloadRiderReceipt(payment: RiderPayment): payment is RiderPayment & { paymentId: string; receipt: string } {
  return !reversed(payment) && Boolean(payment.paymentId && payment.receipt);
}
export const unavailableReceiptLabel = (payment: RiderPayment) => reversed(payment) ? 'Payment reversed' : 'Receipt unavailable';
