import type { User } from '../types';
import type { ApiClient, TokenStore } from './client';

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


export function createAuthApi(client: Pick<ApiClient, 'request'>, tokens: TokenStore) {
  const { request } = client;
  const { clearTokens, setTokens } = tokens;
  async function resolveStaffMobility(email: string, password: string): Promise<Mobility> {
    return request('/auth/mobilities', { method: 'POST', anonymous: true, body: { email, password } });
  }

  async function login(email: string, password: string, account: LoginAccount): Promise<AuthUser> {
    const body = await request<AuthResponse>('/auth/login', {
      method: 'POST',
      body: { email, password, ...account },
      anonymous: true,
    });
    await clearTokens();
    await setTokens(body.accessToken, body.refreshToken);
    return body.user;
  }

  /**
   * Ends the session server-side, then locally.
   *
   * The local clear happens even if the call fails. A logout that leaves the
   * tokens in place because the network blipped is the one failure mode a logout
   * must not have.
   */
  async function logout(refreshToken: string | null): Promise<void> {
    const [local] = await Promise.allSettled([
      Promise.resolve(clearTokens()),
      request<void>('/auth/logout', {
        method: 'POST',
        body: { refreshToken },
        anonymous: true,
      }),
    ]);
    // A failed server revocation cannot keep the local session alive. A secure
    // storage failure must be reported so it can be cleared before closing.
    if (local.status === 'rejected') throw local.reason;
  }

  /** Who the stored token belongs to — used to restore a session on reload. */
  function me(): Promise<AuthUser> {
    return request<AuthUser>('/auth/me');
  }

  return { resolveStaffMobility, login, logout, me };
}
