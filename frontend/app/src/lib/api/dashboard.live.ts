import { createDashboardApi } from '../../../../../packages/shared/src/api/dashboard';
import { request } from './client';
export * from '../../../../../packages/shared/src/api/dashboard';
export const { getFleetSummary, getHubUtilisation, getMonthlyDeployments, getOperationsSummary, getRecoveryCounts } = createDashboardApi({ request });
