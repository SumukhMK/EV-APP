import { createRiderWorkspaceApi } from '../../../../../packages/shared/src/api/riderWorkspace';
import { request } from './client';
export type { RiderWorkspaceData, RiderTicket, TicketRequest } from '../../../../../packages/shared/src/api/riderWorkspace';
export const { getWorkspace, submitTicket, downloadRiderReceipt } = createRiderWorkspaceApi({ request });
