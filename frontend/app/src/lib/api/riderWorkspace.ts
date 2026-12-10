import type { DamageCategory, RiderDetail } from '../../types';
import { IS_LIVE, request } from './client';

export interface RiderTicket {
  id: string;
  vehicle: string;
  issue: string | null;
  status: string;
  opened: string;
  closed: string | null;
}
export interface RiderWorkspaceData {
  rider: RiderDetail;
  vehicle: { model: string; registration: string | null; hub: string; battery: string } | null;
  balance: number;
  nextDue: string | null;
  payments: { paymentId?: string | null; receipt: string | null; date: string; amount: number; kind: string; reversed: boolean }[];
  tickets: RiderTicket[];
  events: { ticket: string; stage: string; at: string }[];
}
export interface TicketRequest { type: 'SERVICE' | 'RSA'; damage: DamageCategory; issue: string; location: string }

export async function downloadRiderReceipt(paymentId: string): Promise<Blob> {
  if (!IS_LIVE) return (await import('./riderWorkspace.mock')).downloadDemoReceipt(paymentId);
  const pdf = await request<Blob>('/rider/me/payments/' + encodeURIComponent(paymentId) + '/receipt', {
    method: 'POST', responseType: 'blob',
  });
  if (pdf?.type !== 'application/pdf' || await pdf.slice(0, 5).text() !== '%PDF-') {
    throw new Error('The server did not return a PDF receipt.');
  }
  return pdf;
}

export async function getWorkspace(): Promise<RiderWorkspaceData> {
  if (IS_LIVE) return request('/rider/me');
  return (await import('./riderWorkspace.mock')).getDemoWorkspace();
}
export async function submitTicket(body: TicketRequest): Promise<void> {
  if (IS_LIVE) await request('/rider/me/tickets', { method: 'POST', body });
  else await (await import('./riderWorkspace.mock')).submitDemoTicket(body);
}
