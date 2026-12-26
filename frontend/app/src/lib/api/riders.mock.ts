import type {
  Facet,
  OnboardRiderRequest,
  Page,
  Platform,
  Rider,
  RiderStatus,
  RiderDetail,
  RiderAssignmentRow,
} from '../../types';
import { confirmedRiderDeposits, depositMovements, riderDeposit, riderDepositPlans, riders } from '../../mocks/riders';
import { assignmentsByVehicle, vehicles } from '../../mocks/vehicles';
import { ApiError, delay, paginate } from './client';
import { RIDER_STATUS_LABEL } from '../labels';
import type { RiderQuery } from './riders.live';

/**
 * OWNER: SMK (contract + mock). Abhiram's rider screens consume this and do
 * not reach into src/mocks. If a rider screen needs a field that isn't here,
 * raise it — the field is added to the type first, then the mock.
 *
 * Test double for the S2 module (see vitest.config.ts).
 */

function match(r: Rider, query: RiderQuery) {
  if (query.status && query.status !== 'ALL' && r.status !== query.status) return false;
  if (query.platform && query.platform !== 'ALL' && r.platform !== query.platform) return false;
  if (query.vehicleState && query.vehicleState !== 'ALL') {
    const vs = vehicles.find((v) => v.id === r.currentVehicleId)?.state;
    if (vs !== query.vehicleState) return false;
  }
  const q = query.q?.trim().toLowerCase();
  if (!q) return true;
  // Everything on the row is searchable, including the platform — the same
  // reason the vehicle search matches its hub.
  return (
    r.name.toLowerCase().includes(q) ||
    r.id.toLowerCase().includes(q) ||
    r.phone.includes(q) ||
    (r.platform ?? '').toLowerCase().includes(q) ||
    (r.currentVehicleId ?? '').toLowerCase().includes(q)
  );
}

export async function listRiders(query: RiderQuery = {}): Promise<Page<Rider>> {
  const filtered = riders.filter((r) => match(r, query));
  return delay(paginate(filtered, query.page ?? 0, query.size ?? 12));
}

export async function riderFacets(query: Omit<RiderQuery, 'status'> = {}): Promise<Facet<RiderStatus>[]> {
  const scoped = riders.filter((r) => match(r, { ...query, status: 'ALL' }));
  const counts = new Map<RiderStatus, number>();
  for (const r of scoped) counts.set(r.status, (counts.get(r.status) ?? 0) + 1);
  const facets: Facet<RiderStatus>[] = [{ value: 'ALL', label: 'All', count: scoped.length }];
  for (const [status, count] of counts) facets.push({ value: status, label: RIDER_STATUS_LABEL[status], count });
  return delay(facets);
}

/** Records the KYC decision. */
export async function decideKyc(id: string, decision: 'VERIFIED' | 'REJECTED'): Promise<Rider> {
  const rider = riders.find((r) => r.id === id);
  if (!rider) throw new ApiError('Rider not found', 404);
  rider.kycStatus = decision;
  return delay({ ...rider }, 300);
}


/** Date of birth and gender of riders onboarded this session, shown on the detail page. */
const detailExtras = new Map<string, Pick<RiderDetail, 'dateOfBirth' | 'gender' | 'depositPaid'>>();

function depositRider(id: string) {
  const rider = riders.find((r) => r.id === id);
  if (!rider) throw new ApiError('Rider not found', 404);
  return rider;
}

function checkDepositAmount(field: string, amount: number) {
  if (amount % 100 !== 0) {
    throw new ApiError('Enter whole rupees — no paise.', 422, field, { code: 'NOT_WHOLE_RUPEES' });
  }
}

export async function recordDepositTopUp(id: string, amount: number, reference: string): Promise<void> {
  const rider = depositRider(id);
  checkDepositAmount('amount', amount);
  if (amount <= 0) throw new ApiError('Enter a top-up greater than zero', 422, 'amount');
  const current = riderDeposit(rider);
  if (current.availableDepositBalance == null || current.depositPlan == null) {
    throw new ApiError("This rider has no recorded available deposit balance", 422, 'amount',
      { code: 'DEPOSIT_BALANCE_UNCONFIRMED' });
  }
  const key = `${id}:${reference}`;
  const previous = depositMovements.get(key);
  if (previous != null) {
    if (previous.amount === amount) return;
    throw new ApiError('This top-up was already recorded with a different amount', 409);
  }
  if (amount > current.depositPlan - rider.depositHeld) {
    throw new ApiError('Top-up cannot be more than the amount needed to reach the deposit plan', 422, 'amount');
  }
  rider.depositHeld += amount;
  depositMovements.set(key, { kind: 'TOP_UP', riderId: id, amount, recordedAt: new Date().toISOString() });
}

export async function getRider(id: string): Promise<RiderDetail> {
  const r = riders.find((x) => x.id === id);
  if (!r) throw new ApiError(`No rider with id ${id}`, 404);
  // The fixture keeps assignment history keyed by bike, because that is the
  // screen it was written for. Turning it round here keeps one source of
  // truth rather than a second list that can disagree with the first.
  const assignments: RiderAssignmentRow[] = Object.entries(assignmentsByVehicle)
    .flatMap(([vehicleId, rows]) =>
      rows
        .filter((a) => a.riderId === id)
        .map((a) => ({
          vehicleId,
          startedOn: a.startedOn,
          endedOn: a.endedOn,
          days: a.days,
          // Artboard 04's rows predate these fields and carry none, so the
          // screen renders a dash — the same as a rider onboarded before V012.
          reason: a.reason ?? null,
          returnCondition: a.returnCondition ?? null,
          closedBy: a.closedBy,
        })),
    )
    .sort((a, b) => b.startedOn.localeCompare(a.startedOn));
  return delay({ ...r, ...detailExtras.get(id), ...riderDeposit(r), assignments });
}

/**
 * Riders a bike can be assigned to: on the register and not already holding
 * one.
 *
 * Deliberately not filtered on KYC. Whether a bike may go out to a rider whose
 * documents are still pending is a rule nobody has stated, and guessing "no"
 * here would strand every rider the onboarding screen creates — nothing in the
 * product verifies KYC yet. The screen shows the status instead and lets the
 * person at the desk decide.
 */
export async function listAssignableRiders(): Promise<Rider[]> {
  // Every rider on the register without a bike — which is what INACTIVE means.
  return delay(riders.filter((r) => !r.currentVehicleId));
}

/** Riders an exchange or a deboard can act on: those actually holding a bike. */
export async function listAssignedRiders(): Promise<Rider[]> {
  return delay(riders.filter((r) => r.currentVehicleId !== null));
}


/**
 * A rider joins the register with no bike and KYC pending — assignment and
 * verification are separate recorded events, which is why the form offers
 * neither. Same reasoning as `createVehicle` landing a bike as INDUCTED.
 */
export async function onboardRider(body: OnboardRiderRequest): Promise<Rider> {
  const phone = body.phone.trim();
  if (riders.some((r) => r.phone === phone)) {
    throw new ApiError('A rider with this phone number is already on the register', 409, 'phone');
  }
  if (body.depositPaid != null && body.depositPaid > body.depositPlan) {
    throw new ApiError('Deposit paid cannot be more than the deposit plan', 422, 'depositPaid');
  }
  const created: Rider = {
    id: nextRiderId(),
    name: body.name.trim(),
    phone,
    status: 'ACTIVE',
    kycStatus: 'PENDING',
    planAmount: body.planAmount,
    depositHeld: body.depositPaid ?? 0,
    billingDay: body.billingDay,
    currentVehicleId: null,
    onboardedOn: body.onboardedOn,
    paymentStatus: 'PENDING',
    duesPaise: 0,
    platform: (body.workingPlatform as Platform) || 'Other',
    paymentDay: body.paymentDay,
    paymentMode: body.paymentMode,
  };
  riders.unshift(created);
  // The register row has no such columns; the detail view does.
  detailExtras.set(created.id, {
    dateOfBirth: body.dateOfBirth ?? null,
    gender: body.gender ?? null,
    depositPaid: body.depositPaid ?? null,
  });
  riderDepositPlans.set(created.id, body.depositPlan);
  if (body.depositPaid != null) confirmedRiderDeposits.set(created.id, body.depositPaid);
  return delay(created, 420);
}

/** Rider ids are `R` plus a zero-padded counter. Continue the fixture's run. */
function nextRiderId() {
  const highest = riders.reduce((max, r) => {
    const n = Number(r.id.slice(1));
    return Number.isFinite(n) && n > max ? n : max;
  }, 0);
  return `R${String(highest + 1).padStart(2, '0')}`;
}
