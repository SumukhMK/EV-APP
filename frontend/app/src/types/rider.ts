import type { Iso8601, Paise } from './common';
import type { PaymentMethod } from './payment';

/**
 * Two statuses, one fact: ACTIVE holds a bike, INACTIVE is on the register
 * without one — freshly onboarded or deboarded alike. A deboard makes a
 * rider INACTIVE and the next assignment makes them ACTIVE; there is no
 * "put back on the register" step (Sumukh, 2026-10-05).
 */
export const RIDER_STATUSES = ['ACTIVE', 'INACTIVE'] as const;

export type RiderStatus = (typeof RIDER_STATUSES)[number];
export type KycStatus = 'PENDING' | 'VERIFIED' | 'REJECTED';
/** Ashok runs two billing cycles today. Both must survive to the backend. */
export type BillingDay =
  | 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY'
  | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

/**
 * The day this rider says they pay.
 *
 * NOT the billing period. `BillingDay` above drives the Monday and Wednesday
 * runs, and the prototype's payment view is fixed Wednesday→Tuesday — yet its
 * rider form offers all seven days. Those two cannot both be true, so this is
 * captured and displayed and feeds no calculation until Ashok says which wins.
 */
/** Legacy onboarding preference retained for existing rider records. */
export type PaymentDay =
  | 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY'
  | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

/**
 * How this rider settles their rent — the standing arrangement, not a receipt.
 *
 * `PaymentMethod` already existed, but only ever on a *transaction*:
 * `RecordPaymentRequest.method` is what the counter picks when money actually
 * lands, and `RiderPaymentRow.method` / `PaymentReceipt.method` are the record
 * of that one collection. Neither answers the question the register is asked
 * every morning — "how does this rider normally pay" — which is what the
 * collections team needs *before* chasing them, not after.
 *
 * So this is the agreed mode, captured once at onboarding, and the per-payment
 * `method` stays free to differ: a rider on UPI who hands over cash one week is
 * recorded as cash for that week and is still a UPI rider.
 *
 * Same three values as `PaymentMethod`, deliberately not a second enum — an
 * agreed mode a collection can never be recorded in would be a trap.
 */
export type PaymentMode = PaymentMethod;

export type Gender = 'MALE' | 'FEMALE' | 'TRANSGENDER';

/**
 * How this rider settles their rent — the standing arrangement, not a receipt.
 *
 * `PaymentMethod` already existed, but only ever on a *transaction*:
 * `RecordPaymentRequest.method` is what the counter picks when money actually
 * lands, and `RiderPaymentRow.method` / `PaymentReceipt.method` are the record
 * of that one collection. Neither answers the question the register is asked
 * every morning — "how does this rider normally pay" — which is what the
 * collections team needs *before* chasing them, not after.
 *
 * So this is the agreed mode, captured once at onboarding, and the per-payment
 * `method` stays free to differ: a rider on UPI who hands over cash one week is
 * recorded as cash for that week and is still a UPI rider.
 */
export type Platform =
  | 'Zomato'
  | 'Swiggy'
  | 'Swiggy Instamart'
  | 'Zepto'
  | 'Blinkit'
  | 'Flipkart Minutes'
  | 'Porter'
  | 'Dunzo'
  | 'Ownly'
  | 'EatSure'
  | 'BigBasket'
  | 'Borzo'
  | 'Other';

/** Which of the four identity fields have completed their OTP round-trip. */
export interface RiderVerification {
  aadhaarVerified: boolean;
  primaryVerified: boolean;
  whatsappVerified: boolean;
  alternate1Verified: boolean;
}

export interface Rider {
  id: string;
  name: string;
  phone: string;
  status: RiderStatus;
  kycStatus: KycStatus;
  /** Weekly rent in paise. */
  planAmount: Paise;
  /**
   * The deposit held against this rider, in paise. Settled on deboard — the
   * deboard screen computes the refund from it.
   *
   * NOTE FOR SMK REVIEW: added for Task 19. The deposit previously lived only
   * in `OnboardRiderRequest`; the deboard screen needs it on the record to
   * show what is held and what comes back.
   */
  depositHeld: Paise;
  billingDay: BillingDay;
  currentVehicleId: string | null;
  onboardedOn: Iso8601;
  /** Derived from the current period; the list screen colours a chip with it. */
  paymentStatus: 'PAID' | 'PARTIAL' | 'OVERDUE' | 'PENDING';
  /** Unpaid rent plus open charges, in paise. Weighed against the deposit before a bike goes out. */
  duesPaise: Paise;
  platform: Platform;
  /** The day this rider says they pay. Captured, not acted on — see PaymentDay. */
  paymentDay: PaymentDay;
  /** How this rider has agreed to pay. See `PaymentMode`. */
  paymentMode: PaymentMode;
}

/**
 * What the onboard-rider form sends (screen 09).
 *
 * A new rider lands on the register with no bike and KYC pending — both are
 * consequences of the workflow, not inputs, so the form does not offer them.
 * Assignment is a separate recorded event; see `AssignVehicleRequest`.
 */
export interface OnboardRiderRequest {
  // Identity — step 1. Aadhaar is the record the team actually trusts.
  aadhaarNumber: string;
  name: string;
  permanentAddress: string;
  /** Read off the Aadhaar card; both optional. ISO date. */
  dateOfBirth?: string | null;
  gender?: Gender | null;

  // Contact — step 2. One spare number beside the rider's own: the counter
  // asks for a single alternate, and a second slot only ever came back empty.
  phone: string;
  whatsappNumber: string;
  alternateNumber1: string;

  // Local address — step 3.
  localAddress: string;
  city: string;
  state: string;
  pinCode: string;
  /** "12.892425,77.649213" as captured on the phone. */
  locationCoordinates: string | null;

  // Optional documents — step 4.
  panNumber: string | null;
  drivingLicence: string | null;

  // Commercial — step 5.
  workingPlatform: string;
  platformRiderId: string | null;
  planAmount: Paise;
  billingDay: BillingDay;
  /** Captured, not acted on. See PaymentDay. */
  paymentDay: PaymentDay;
  /** How this rider has agreed to pay. See `PaymentMode`. */
  paymentMode: PaymentMode;
  depositPlan: Paise;
  depositPaid: Paise;
  onboardedOn: Iso8601;

  /** Every flag must be true before the request is allowed to be sent. */
  verification: RiderVerification;

  /**
   * The bike handed over at the counter. Optional: the prototype assigns one
   * during onboarding, but our contract keeps assignment a separate recorded
   * event, so a rider can still be registered with nothing to ride.
   */
  vehicleId: string | null;
}

/**
 * One bike a rider has held. The mirror of `AssignmentHistoryRow`, which
 * answers the same question from the bike's side.
 *
 * `endedOn` is null while the assignment is open, which is what makes the
 * current bike the first row of its own history rather than a special case.
 */
export interface RiderAssignmentRow {
  vehicleId: string;
  startedOn: Iso8601;
  endedOn: Iso8601 | null;
  days: number;
  reason: string | null;
  returnCondition: string | null;
  closedBy: string | null;
}

/** A rider plus the bikes they have held (`GET /riders/{id}`). */
export interface RiderDetail extends Rider {
  hasLoginAccount?: boolean;
  assignments: RiderAssignmentRow[];

  /**
   * The onboarding answers the register started keeping in V012.
   *
   * All optional: every rider onboarded before that migration has none, and
   * the screen shows a dash rather than pretending the operator left a
   * required field blank.
   *
   * No Aadhaar here. It is stored encrypted and never returned, not masked.
   */
  permanentAddress?: string | null;
  dateOfBirth?: string | null;
  gender?: Gender | null;
  whatsappNumber?: string | null;
  alternateNumber1?: string | null;
  localAddress?: string | null;
  city?: string | null;
  state?: string | null;
  pinCode?: string | null;
  locationCoordinates?: string | null;
  panNumber?: string | null;
  drivingLicence?: string | null;
  platformRiderId?: string | null;
  depositPaid?: number | null;
  depositPlan?: Paise | null;
  availableDepositBalance?: Paise | null;
}
