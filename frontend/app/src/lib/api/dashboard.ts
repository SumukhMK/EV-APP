/**
 * The dashboard module the screens import. It is the live API client; the
 * fixtures in dashboard.mock.ts are test doubles only (see vitest.config.ts).
 */
export {
  getFleetSummary,
  getHubUtilisation,
  getMonthlyDeployments,
  getOperationsSummary,
  getRecoveryCounts,
} from './dashboard.live';
