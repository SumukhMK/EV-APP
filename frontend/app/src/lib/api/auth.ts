import { createAuthApi } from '../../../../../packages/shared/src/api/auth';
import { request } from './client';
import * as tokens from './tokens';
export * from '../../../../../packages/shared/src/api/auth';
export const { resolveStaffMobility, fleetByDomain, listMobilities, login, logout, me } = createAuthApi({ request }, tokens);