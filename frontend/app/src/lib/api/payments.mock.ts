import type { Collections, Payment, RecordPaymentRequest, RiderAccount, TodayCollections } from '../../types';
import * as ledger from '../../mocks/payments';
import { ApiError, delay } from './client';

/** Demo mode: the same calls against an in-memory ledger shaped like the API's. */

export async function getCollections(): Promise<Collections> {
  return delay(ledger.collections());
}

export async function getRiderAccount(riderId: string): Promise<RiderAccount> {
  const account = ledger.riderAccount(riderId);
  if (!account) throw new ApiError(`No rider with id ${riderId}`, 404);
  return delay(account);
}

export async function recordPayment(req: RecordPaymentRequest): Promise<Payment> {
  return delay(ledger.recordPayment(req));
}

export async function reversePayment(paymentId: string, reason: string): Promise<Payment> {
  return delay(ledger.reversePayment(paymentId, reason));
}

export async function markReceiptIssued(paymentId: string): Promise<void> {
  ledger.markReceiptIssued(paymentId);
  return delay(undefined);
}

export async function getPayment(paymentId: string): Promise<Payment> {
  const payment = ledger.paymentById(paymentId);
  if (!payment) throw new ApiError('Payment not found', 404);
  return delay(payment);
}

/** Render the fixture receipt using the same design as rider downloads. */
export async function downloadReceiptPdf(paymentId: string): Promise<Blob> {
  const payment = ledger.paymentById(paymentId);
  if (!payment) throw new ApiError('Payment not found', 404);
  if (payment.reversesId || payment.reversed) throw new ApiError('Payment reversed', 409);
  if (!payment.receiptNo) throw new ApiError('Receipt unavailable', 409);
  const { demoReceiptPdf } = await import('./demoReceiptPdf');
  return delay(demoReceiptPdf(payment, payment.receiptNo));
}

export async function getTodayCollections(date?: string): Promise<TodayCollections> {
  const day = date ?? new Date().toISOString().slice(0, 10);
  return delay(ledger.received(day, day));
}

export async function getPaymentsReceived(from: string, to: string): Promise<TodayCollections> {
  return delay(ledger.received(from, to));
}
