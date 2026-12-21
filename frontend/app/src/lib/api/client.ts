import { createApiClient } from '../../../../../packages/shared/src/api/client';
import * as tokens from './tokens';
export { ApiError, delay, paginate } from '../../../../../packages/shared/src/api/client';
export type { RequestOptions } from '../../../../../packages/shared/src/api/client';
export const API_BASE = import.meta.env.VITE_API_BASE?.trim().replace(/\/+$/, '') || '/api/v1';
export const { request, downloadFile, setSessionExpiredHandler } = createApiClient({ baseUrl: API_BASE, tokens });
