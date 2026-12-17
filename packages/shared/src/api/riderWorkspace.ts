import type { DamageCategory, RiderDetail } from '../types';
import type { ApiClient } from './client';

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

export function createRiderWorkspaceApi(client: Pick<ApiClient, 'request'>) {
  const { request } = client;
  async function downloadRiderReceipt(paymentId: string): Promise<Blob> {
    const pdf = await request<Blob>('/rider/me/payments/' + encodeURIComponent(paymentId) + '/receipt', {
      method: 'POST', responseType: 'blob',
    });
    if (pdf?.type !== 'application/pdf' || await pdf.slice(0, 5).text() !== '%PDF-') {
      throw new Error('The server did not return a PDF receipt.');
    }
    return pdf;
  }

  async function getWorkspace(): Promise<RiderWorkspaceData> {
    return request('/rider/me');
  }
  async function submitTicket(body: TicketRequest): Promise<void> {
    await request('/rider/me/tickets', { method: 'POST', body });
  }

  return { getWorkspace, submitTicket, downloadRiderReceipt };
}
