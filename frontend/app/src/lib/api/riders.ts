/**
 * The riders module the screens import. It is the live API client; the
 * fixtures in riders.mock.ts are test doubles only (see vitest.config.ts).
 */
export {
  listRiders,
  riderFacets,
  getRider,
  decideKyc,
  listAssignableRiders,
  listAssignedRiders,
  onboardRider,
  recordDepositTopUp,
} from './riders.live';
export type { RiderQuery } from './riders.live';
