import { ApiError } from './client';

/** The same server error shape on both front ends. Never print request bodies. */
export function failureMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status >= 500) return 'The server hit a problem. Please try again in a moment.';
    return error.message;
  }
  if (error instanceof Error && error.name === 'AbortError') {
    return 'The server took too long to respond. Please try again.';
  }
  return 'Cannot reach the server. Check your connection and try again.';
}
