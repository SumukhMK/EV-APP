import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { setSessionExpiredHandler } from '../lib/api/client';
import { login as apiLogin, logout as apiLogout, me, type AuthUser, type LoginAccount } from '../lib/api/auth';
import { clearTokens, getRefreshToken, hasSession } from '../lib/api/tokens';
import { SessionContext, type SessionUser, type SessionValue } from './sessionContext';

/**
 * The session. Sign-in hits the API, the role comes off a signed token, and a
 * reload restores the session from the stored token.
 */

/**
 * Who the screens see before anyone has signed in. Routes are gated on
 * `signedIn`, so nothing renders against it; it holds the narrowest role so
 * that a slip shows less, never more.
 */
const SIGNED_OUT: SessionUser = { name: '', roleKey: 'FLEET_STAFF', email: '' };

function toSessionUser(user: AuthUser): SessionUser {
  return { name: user.name, roleKey: user.role, email: user.email };
}

export function SessionProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null);
  // A stored token is only a claim to a session. It stays a claim until
  // /auth/me agrees, so first load starts as restoring, not as signed in.
  const [restoring, setRestoring] = useState(() => hasSession());
  const alive = useRef(true);

  useEffect(() => {
    alive.current = true;
    return () => {
      alive.current = false;
    };
  }, []);

  useEffect(() => {
    if (!hasSession()) return;
    me()
      .then((restored) => {
        if (alive.current) setUser(restored);
      })
      .catch(() => {
        // Expired, revoked, or the user is gone. Drop it rather than keep a
        // token that will fail the next real call.
        clearTokens();
      })
      .finally(() => {
        if (alive.current) setRestoring(false);
      });
  }, []);

  // The client cannot navigate, so it reports a dead session here instead.
  // Without this, a refresh that fails mid-session leaves the rail drawn
  // around screens whose every request is now a 401.
  useEffect(() => {
    setSessionExpiredHandler(() => setUser(null));
    return () => setSessionExpiredHandler(null);
  }, []);

  const signIn = useCallback(async (email: string, password: string, account: LoginAccount) => {
    setUser(await apiLogin(email, password, account));
  }, []);

  const signOut = useCallback(() => {
    const refreshToken = getRefreshToken();
    // Local state first: the user asked to leave and should not wait on the
    // network to do it. The call still revokes the token server-side.
    setUser(null);
    void apiLogout(refreshToken);
  }, []);

  const value = useMemo<SessionValue>(
    () => ({
      user: user ? toSessionUser(user) : SIGNED_OUT,
      tenant: user?.tenantName ?? '',
      signedIn: user !== null,
      restoring,
      signIn,
      signOut,
    }),
    [user, restoring, signIn, signOut],
  );

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}
