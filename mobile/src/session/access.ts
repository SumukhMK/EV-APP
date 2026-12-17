import type { UserRole } from '@fleetech/shared/types';

/** Audience of this mobile release. The server still enforces every endpoint. */
export const mobileLoginAccount = { accountType: 'RIDER' } as const;
export function hasRiderAccess(role: UserRole | null | undefined): boolean {
  return role === 'RIDER';
}
