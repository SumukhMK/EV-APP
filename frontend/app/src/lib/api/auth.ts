import type { User } from '../../types';
import { request } from './client';
import { clearTokens, setTokens } from './tokens';

/**
 * The real auth calls (S0). Unlike every other module here there is no test
 * double: a fake login has nothing to authenticate against.
 */

/**
 * The signed-in user. It is `User` plus the operator's name, which only the
 * auth endpoints return — on a user list every row shares the caller's tenant,
 * so repeating it per row would say nothing.
 */
export interface AuthUser extends User {
  tenantName: string;
}

interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  user: AuthUser;
}

/**
 * Exchanges credentials for a token pair.
 *
 * `anonymous` because there is no session yet to refresh — without it a wrong
 * password would trigger a refresh attempt on the way to reporting itself.
 */
export type LoginAccount = { accountType: 'RIDER' } | { accountType: 'STAFF'; mobilityId: string };
export interface Mobility { id: string; name: string }

export async function resolveStaffMobility(email: string, password: string): Promise<Mobility> {
  return request('/auth/mobilities', { method: 'POST', anonymous: true, body: { email, password } });
}

export async function login(email: string, password: string, account: LoginAccount): Promise<AuthUser> {
  const body = await request<AuthResponse>('/auth/login', {
    method: 'POST',
    body: { email, password, ...account },
    anonymous: true,
  });
  clearTokens();
  setTokens(body.accessToken, body.refreshToken);
  return body.user;
}

/**
 * Ends the session server-side, then locally.
 *
 * The local clear happens even if the call fails. A logout that leaves the
 * tokens in place because the network blipped is the one failure mode a logout
 * must not have.
 */
export async function logout(refreshToken: string | null): Promise<void> {
  clearTokens();
  try {
    await request<void>('/auth/logout', {
      method: 'POST',
      body: { refreshToken },
      anonymous: true,
    });
  } catch {
    // Already expired, or unreachable. Either way the session ends here.
  }
}

/** Who the stored token belongs to — used to restore a session on reload. */
export function me(): Promise<AuthUser> {
  return request<AuthUser>('/auth/me');
}
