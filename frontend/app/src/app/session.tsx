import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { IS_LIVE, setSessionExpiredHandler } from '../lib/api/client';
import { login as apiLogin, logout as apiLogout, me, type LoginAccount, type AuthUser } from '../lib/api/auth';
import { clearTokens, getRefreshToken, hasSession } from '../lib/api/tokens';
import { SessionContext, type DemoUser, type SessionValue } from './sessionContext';

import { DEMO_ACCOUNTS, DEMO_MOBILITY, verifyDemoCredentials } from './demoAccounts';
import { ApiError } from '../lib/api/client';

const STORAGE_KEY = 'fleetech.demo.account';


function toDemoUser(user: AuthUser): DemoUser {
  return { name: user.name, roleKey: user.role, email: user.email };
}

export function SessionProvider({ children }: { children: ReactNode }) {
  return IS_LIVE ? <LiveSession>{children}</LiveSession> : <MockSession>{children}</MockSession>;
}

function LiveSession({ children }: { children: ReactNode }) {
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
      user: user ? toDemoUser(user) : DEMO_ACCOUNTS[0],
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

function MockSession({ children }: { children: ReactNode }) {
  const [account, setAccount] = useState<DemoUser | null>(() => {
    try {
      const email = sessionStorage.getItem(STORAGE_KEY);
      return DEMO_ACCOUNTS.find((candidate) => candidate.email === email) ?? null;
    } catch {
      return null;
    }
  });

  const value = useMemo<SessionValue>(() => ({
    user: account ?? DEMO_ACCOUNTS[0],
    tenant: DEMO_MOBILITY.name,
    signedIn: account !== null,
    restoring: false,
    signIn: async (email, password, selection) => {
      const match = verifyDemoCredentials(email, password);
      const validSelection = selection.accountType === 'RIDER' ? match.roleKey === 'RIDER'
        : match.roleKey !== 'RIDER' && selection.mobilityId === DEMO_MOBILITY.id;
      if (!validSelection) throw new ApiError('Invalid account type, email or password', 401);
      try { sessionStorage.setItem(STORAGE_KEY, match.email); } catch { /* In-memory session. */ }
      setAccount(match);
    },
    signOut: () => {
      try { sessionStorage.removeItem(STORAGE_KEY); } catch { /* In-memory session. */ }
      setAccount(null);
    },
  }), [account]);

  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}
