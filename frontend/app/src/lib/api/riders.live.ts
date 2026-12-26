import type {
  Facet,
  OnboardRiderRequest,
  Page,
  Platform,
  Rider,
  RiderStatus,
  RiderDetail,
  VehicleState,
} from '../../types';
import { request } from './client';

/** Filters and paging for the rider list and its facets. */
export interface RiderQuery {
  page?: number;
  size?: number;
  q?: string;
  status?: RiderStatus | 'ALL';
  platform?: Platform | 'ALL';
  vehicleState?: VehicleState | 'ALL';
}

/**
 * The riders module against the real API (S2).
 *
 * Same "no mapping layer" contract as vehicles.live.ts: RiderResponse was
 * written field-for-field against Rider, so the JSON is the type.
 */
function filters(query: RiderQuery) {
  return { q: query.q, status: query.status, platform: query.platform, vehicleState: query.vehicleState };
}

export function listRiders(query: RiderQuery = {}): Promise<Page<Rider>> {
  return request<Page<Rider>>('/riders', { query: { ...filters(query), page: query.page, size: query.size } });
}

export function riderFacets(query: Omit<RiderQuery, 'status'> = {}): Promise<Facet<RiderStatus>[]> {
  return request<Facet<RiderStatus>[]>('/riders/facets', { query: filters(query) });
}

/** Records the KYC decision. SA/FA only on the API. */
export function decideKyc(id: string, decision: 'VERIFIED' | 'REJECTED'): Promise<Rider> {
  return request<Rider>(`/riders/${encodeURIComponent(id)}/kyc`, { method: 'POST', body: { decision } });
}

/** Puts a deboarded rider back on the active register. */

export function getRider(id: string): Promise<RiderDetail> {
  return request<RiderDetail>(`/riders/${encodeURIComponent(id)}`);
}

export function recordDepositTopUp(id: string, amount: number, reference: string): Promise<void> {
  return request(`/riders/${encodeURIComponent(id)}/deposit/top-ups`, { method: 'POST', body: { amount, reference } });
}

export function listAssignableRiders(): Promise<Rider[]> {
  return request<Rider[]>('/riders/assignable');
}

export function listAssignedRiders(): Promise<Rider[]> {
  return request<Rider[]>('/riders/assigned');
}


export function onboardRider(body: OnboardRiderRequest): Promise<Rider> {
  return request<Rider>('/riders', { method: 'POST', body });
}
