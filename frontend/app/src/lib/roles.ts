import type { UserRole } from '../types';

/**
 * Cosmetic gate, not a security boundary — matching `app/session.tsx`'s own
 * framing: "there is no auth in this build and there must not appear to be".
 * These hide a button the same way the nav hides a whole section for a role,
 * so the demo shows each persona a plausible screen; the real enforcement is
 * server-side and comes with the backend. Any route is still reachable by
 * typing its URL, on purpose — these guard the action, not the page.
 */

/** The registry record is corrected by fleet and admin roles; the service
 *  desk inspects and repairs it, it does not re-edit the record. Fleet staff
 *  add bikes but do not edit the record. */
export function canEditVehicle(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN';
}

/** Adding a bike to the registry is day-to-day fleet work (induction); the
 *  service manager runs the workshop and does not induct bikes. */
export function canAddVehicle(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN' || role === 'FLEET_STAFF';
}

/** Assigning, exchanging and deboarding bikes is fleet work; the service
 *  manager never touches the rider lifecycle. */
export function canManageAssignments(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN' || role === 'FLEET_STAFF';
}

/** Only the roles the Money nav section is shown to may collect a payment;
 *  the service manager and fleet staff cannot open the payment run at all. */
export function canCollectPayments(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN';
}

/** Approving or rejecting a rider's KYC is an admin decision. */
export function canDecideKyc(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN';
}

/** Only an admin may hand over a bike while the rider owes more than the deposit. */
export function canOverrideDues(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN';
}

/** Fleet and admin decide liability and release the bike; the service manager
 *  runs the workshop but does not decide who pays. */
export function canCloseServiceJob(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN' || role === 'FLEET_STAFF';
}

/** Fleet and workshop teams both receive, inspect and route vehicles. */
export function canManageService(role: UserRole): boolean {
  return ['SUPER_ADMIN', 'FLEET_ADMIN', 'SERVICE_MANAGER', 'FLEET_STAFF'].includes(role);
}

/** The kept Aadhaar copy is for admins only, matching the endpoint. */
export function canViewAadhaarCopy(role: UserRole): boolean {
  return role === 'SUPER_ADMIN' || role === 'FLEET_ADMIN';
}
