import { getRider } from './riders.mock';
import { getVehicle } from './vehicles.mock';
import { getRiderAccount, getCollections, getPayment, markReceiptIssued } from './payments.mock';
import { ApiError } from './client';
import { listServiceJobs, createServiceJob } from './serviceJobs.mock';
import type { RiderWorkspaceData, TicketRequest } from './riderWorkspace';

const DEMO_RIDER_ID = 'R03';

export async function getDemoWorkspace(): Promise<RiderWorkspaceData> {
  const [rider, account, collections, allJobs] = await Promise.all([
    getRider(DEMO_RIDER_ID), getRiderAccount(DEMO_RIDER_ID), getCollections(), listServiceJobs(),
  ]);
  const jobs = allJobs.filter((job) => job.riderId === rider.id)
    .sort((a, b) => b.createdOn.localeCompare(a.createdOn));
  const bike = rider.currentVehicleId ? await getVehicle(rider.currentVehicleId) : null;
  return {
    rider,
    vehicle: bike && { model: bike.model, registration: bike.registrationNumber, hub: bike.hub, battery: bike.batteryType },
    balance: account.owes,
    nextDue: collections.rows.find((row) => row.riderId === rider.id)?.dueBy ?? null,
    payments: account.lines.filter((line) => line.paymentId).map((line) => ({
      paymentId: line.paymentId, receipt: line.receiptNo, kind: line.kind, date: line.date, amount: Math.abs(line.amount), reversed: line.reversed,
    })),
    tickets: jobs.map((job) => ({ id: job.id, vehicle: job.vehicleId, issue: job.damageNotes,
      status: job.status, opened: job.createdOn, closed: job.closedOn })),
    events: jobs.flatMap((job) => job.activity.map((event) => ({ ticket: job.id, stage: event.queue, at: event.occurredOn }))),
  };
}

export async function submitDemoTicket(request: TicketRequest) {
  const rider = await getRider(DEMO_RIDER_ID);
  if (!rider.currentVehicleId) throw new Error('You need an assigned vehicle to request service');
  await createServiceJob({
    vehicleId: rider.currentVehicleId, riderId: rider.id, source: request.type === 'RSA' ? 'RSA' : 'WALK_IN',
    damageCategory: request.damage, queue: 'ASSESSMENT', damageNotes: request.issue, location: request.location,
    createdBy: rider.name,
  });
}

export async function downloadDemoReceipt(paymentId: string) {
  const payment = await getPayment(paymentId);
  if (payment.riderId !== DEMO_RIDER_ID) throw new ApiError('Payment not found', 404);
  if (payment.reversed || payment.reversesId) throw new ApiError('Payment reversed', 409);
  if (!payment.receiptNo) throw new ApiError('Receipt unavailable', 409);
  const { demoReceiptPdf } = await import('./demoReceiptPdf');
  const pdf = demoReceiptPdf(payment, payment.receiptNo);
  await markReceiptIssued(paymentId);
  return pdf;
}
