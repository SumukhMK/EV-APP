import type { StatusTone } from '../theme/tokens';
import type {
  DeboardReason,
  DunningStage,
  Gender,
  ExchangeReason,
  KycStatus,
  BillingDay,
  PaymentDay,
  PaymentMethod,
  PaymentStatus,
  ReturnCondition,
  RiderStatus,
  UserRole,
  UserStatus,
  VehicleState,
} from '../types';

/**
 * Wire enum → the words Ashok's team actually uses, plus the one colour each
 * is allowed to take. Screens never spell a status themselves.
 */

export const VEHICLE_STATE_LABEL: Record<VehicleState, string> = {
  INDUCTED: 'New bike',
  READY_TO_DEPLOY: 'Ready to Deploy',
  DEPLOYED: 'With rider',
  RETURNED: 'Returned',
  RECOVERY: 'Recovery',
  UNDER_REPAIR: 'In Service',
  QC_PENDING: 'Quality Check',
  ACCIDENT: 'Accident',
  RETIRED: 'Retired',
};

export const VEHICLE_STATE_TONE: Record<VehicleState, StatusTone> = {
  INDUCTED: 'neutral',
  READY_TO_DEPLOY: 'accent',
  DEPLOYED: 'good',
  RETURNED: 'neutral',
  RECOVERY: 'warn',
  UNDER_REPAIR: 'warn',
  QC_PENDING: 'caution',
  ACCIDENT: 'bad',
  RETIRED: 'neutral',
};

/**
 * The six main gates every `VehicleState` belongs to — a display-only
 * grouping, no schema change. Lifecycle timelines lead with the gate (bold,
 * one colour per gate) and show the specific state underneath as the
 * lighter sub-stage. See docs/superpowers/specs for the source proposal.
 */
export const VEHICLE_GATES = ['ONBOARDING', 'QC', 'ACTIVE', 'SERVICE', 'RTD', 'RETIRED'] as const;
export type VehicleGate = (typeof VEHICLE_GATES)[number];

export const VEHICLE_STATE_GATE: Record<VehicleState, VehicleGate> = {
  INDUCTED: 'ONBOARDING',
  QC_PENDING: 'QC',
  READY_TO_DEPLOY: 'RTD',
  DEPLOYED: 'ACTIVE',
  RECOVERY: 'ACTIVE',
  ACCIDENT: 'ACTIVE',
  RETURNED: 'SERVICE', // legacy state — sits between a return and its repair
  UNDER_REPAIR: 'SERVICE',
  RETIRED: 'RETIRED',
};

export const VEHICLE_GATE_LABEL: Record<VehicleGate, string> = {
  ONBOARDING: 'New bike',
  QC: 'Quality Check',
  ACTIVE: 'Out in the field', // with a rider, being recovered, or in an accident — not all of them have a rider
  SERVICE: 'Service',
  RTD: 'Ready to Deploy',
  RETIRED: 'Retired',
};

export const VEHICLE_GATE_TONE: Record<VehicleGate, StatusTone> = {
  ONBOARDING: 'neutral',
  QC: 'caution',
  ACTIVE: 'good',
  SERVICE: 'warn',
  RTD: 'accent',
  RETIRED: 'neutral',
};


export const PAYMENT_STATUS_LABEL: Record<PaymentStatus, string> = {
  PAID: 'Paid',
  PARTIAL: 'Partial',
  OVERDUE: 'Overdue',
  PENDING: 'Pending',
};

export const PAYMENT_STATUS_TONE: Record<PaymentStatus, StatusTone> = {
  PAID: 'good',
  PARTIAL: 'caution',
  OVERDUE: 'bad',
  PENDING: 'neutral',
};

export const RIDER_STATUS_LABEL: Record<RiderStatus, string> = {
  ACTIVE: 'Active',
  INACTIVE: 'Inactive',
};

export const RIDER_STATUS_TONE: Record<RiderStatus, StatusTone> = {
  ACTIVE: 'good',
  INACTIVE: 'neutral',
};

export const KYC_STATUS_LABEL: Record<KycStatus, string> = {
  PENDING: 'KYC pending',
  VERIFIED: 'Verified',
  REJECTED: 'Rejected',
};

export const KYC_STATUS_TONE: Record<KycStatus, StatusTone> = {
  PENDING: 'caution',
  VERIFIED: 'good',
  REJECTED: 'bad',
};

export const DUNNING_LABEL: Record<DunningStage, string> = {
  REMINDER_DUE: 'Send a reminder',
  WARNING_1: 'First warning',
  WARNING_2: 'Second warning',
  REPOSSESSION_DUE: 'Take the bike back',
};

export const DUNNING_TONE: Record<DunningStage, StatusTone> = {
  REMINDER_DUE: 'neutral',
  WARNING_1: 'caution',
  WARNING_2: 'warn',
  REPOSSESSION_DUE: 'bad',
};

export const PAYMENT_METHOD_LABEL: Record<PaymentMethod, string> = {
  UPI: 'UPI',
  CASH: 'Cash',
  BANK_TRANSFER: 'Bank transfer',
};

export const RETURN_CONDITION_LABEL: Record<ReturnCondition, string> = {
  NONE: 'No damage',
  MINOR: 'Small damage',
  MAJOR: 'Big damage',
  ACCIDENT: 'Accident',
};

export const RETURN_CONDITION_TONE: Record<ReturnCondition, StatusTone> = {
  NONE: 'good',
  MINOR: 'caution',
  MAJOR: 'warn',
  ACCIDENT: 'bad',
};

export const EXCHANGE_REASON_LABEL: Record<ExchangeReason, string> = {
  BREAKDOWN: 'Breakdown',
  BATTERY_ISSUE: 'Battery issue',
  ACCIDENT: 'Accident',
  SERVICE_REQUIRED: 'Service required',
  RIDER_REQUEST: 'Rider request',
  UPGRADE: 'Plan upgrade',
  OTHER: 'Other',
};

export const USER_ROLE_LABEL: Record<UserRole, string> = {
  RIDER: 'Rider',
  SUPER_ADMIN: 'Super admin',
  FLEET_ADMIN: 'Fleet admin',
  FLEET_STAFF: 'Fleet staff',
  SERVICE_MANAGER: 'Service manager',
};

export const USER_ROLE_TONE: Record<UserRole, StatusTone> = {
  RIDER: 'neutral',
  SUPER_ADMIN: 'accent',
  FLEET_ADMIN: 'good',
  FLEET_STAFF: 'neutral',
  SERVICE_MANAGER: 'caution',
};

/**
 * A one-line description of what each role is for. Enforced server-side later;
 * shown here so the screen explains the roles it lists rather than assuming
 * the reader already knows them.
 */
export const USER_ROLE_SCOPE: Record<UserRole, string> = {
  RIDER: 'Access to your own rental, service requests and payments.',
  SUPER_ADMIN: 'The platform owner. Every tenant, every bike, plans and the shared blacklist.',
  FLEET_ADMIN: 'Runs one fleet end to end — bikes, riders, rent, service, dashboards.',
  FLEET_STAFF: 'Day-to-day bike work: adding bikes, checking them, recording returns.',
  SERVICE_MANAGER: 'The workshop: repairs, QC checks and what a repair costs.',
};

export const USER_STATUS_LABEL: Record<UserStatus, string> = {
  ACTIVE: 'Active',
  INVITED: 'Invited',
  DISABLED: 'Disabled',
};

export const USER_STATUS_TONE: Record<UserStatus, StatusTone> = {
  ACTIVE: 'good',
  INVITED: 'caution',
  DISABLED: 'neutral',
};

/** Today's swap networks. A price list, not a schema — hence not an enum. */
export const BATTERY_VENDORS = [
  'Sun Mobility',
  'Battery Smart',
  'Yuma',
  'Honda Swap',
] as const;

/** Today's OEMs, same reasoning. */
export const VEHICLE_MAKES = ['e-Connects', 'e-Sprinto', 'OPG Mobility', 'Odysee', 'Stella'] as const;

export const DEBOARD_REASON_LABEL: Record<DeboardReason, string> = {
  RECOVERED_BY_TEAM: 'Recovered by team',
  ACCIDENT: 'Accident',
  LEFT_AT_HUB: 'Rider left it at the hub',
  LEFT_AT_ROADSIDE: 'Rider left it at the roadside',
  SERVICE_ISSUE: 'Service issue',
  PAYMENT_ISSUE: 'Payment issue',
  WENT_HOME: 'Gone to hometown',
  RETURNED: 'Returned',
  OTHER: 'Other',
};

/** Any of the seven days can be a rider's billing day (V020). */
export const PAYMENT_DAY_LABEL: Record<PaymentDay, string> = {
  MONDAY: 'Monday',
  TUESDAY: 'Tuesday',
  WEDNESDAY: 'Wednesday',
  THURSDAY: 'Thursday',
  FRIDAY: 'Friday',
  SATURDAY: 'Saturday',
  SUNDAY: 'Sunday',
};

/** The same seven days, for the billing day a rider's week ends on. */
export const BILLING_DAY_LABEL: Record<BillingDay, string> = PAYMENT_DAY_LABEL;

/** The form's words for a gender code; the scan dialog and the rider record show the same. */
export const GENDER_LABEL: Record<Gender, string> = {
  MALE: 'Male',
  FEMALE: 'Female',
  TRANSGENDER: 'Transgender',
};

/**
 * Today's price list, in paise, offered as suggestions in a combobox that
 * still accepts a typed amount. Not an enum: a tier change would otherwise be
 * a repo change, and Ashok changes them.
 */
export const WEEKLY_PLAN_TIERS = [179900, 189900, 199900, 209900, 219900] as const;
export const DEPOSIT_TIERS = [500000, 1000000] as const;

/** The gig platforms riders work for. Free text is allowed alongside. */
export const WORKING_PLATFORMS = [
  'Zomato', 'Swiggy', 'Ownly', 'EatSure', 'Zepto', 'Blinkit',
  'Swiggy Instamart', 'Flipkart Minutes', 'BigBasket', 'Porter',
  'Borzo', 'Dunzo', 'Other',
] as const;

/** Suggested return destinations. An operator override requires a reason. */
export const CONDITION_DEFAULT_STATE: Record<ReturnCondition, VehicleState> = {
  NONE: 'QC_PENDING',
  MINOR: 'UNDER_REPAIR',
  MAJOR: 'UNDER_REPAIR',
  ACCIDENT: 'ACCIDENT',
};
