import { createContext, useCallback, useContext, useEffect, useRef, useState, type PropsWithChildren } from 'react';
import { AppState } from 'react-native';
import { useQueryClient } from '@tanstack/react-query';
import type { AuthUser } from '@fleetech/shared/api/auth';
import { ApiError } from '@fleetech/shared/api/client';
import { failureMessage } from '@fleetech/shared/api/failure';
import { canManageService } from '@fleetech/shared/roles';
import { auth, client, tokens } from '../api';
import { configurationError } from '../config';

interface Session {
  user: AuthUser | null;
  restoring: boolean;
  error: string | null;
  restore(): Promise<void>;
  signIn(email: string, password: string): Promise<void>;
  signOut(): Promise<void>;
}
const Context = createContext<Session | null>(null);
export function SessionProvider({ children }: PropsWithChildren) {
  const cache = useQueryClient();
  const [user, setUser] = useState<AuthUser | null>(null);
  const [restoring, setRestoring] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const userRef = useRef<AuthUser | null>(null);
  const attempt = useRef(0);
  const commitUser = useCallback((value: AuthUser | null) => {
    userRef.current = value;
    setUser(value);
  }, []);
  const restore = useCallback(async () => {
    const current = ++attempt.current;
    setRestoring(true);
    setError(null);
    try {
      if (configurationError) return;
      await tokens.hydrate();
      if (!tokens.getRefreshToken()) return;
      const restored = await auth.me();
      if (current !== attempt.current) return;
      if (!canManageService(restored.role)) {
        await tokens.clearTokens();
        setError('This build is for staff. Please use the rider website for your rider account.');
        return;
      }
      commitUser(restored);
    } catch (cause) {
      if (current === attempt.current) {
        setError(cause instanceof ApiError ? failureMessage(cause)
          : 'Could not restore your session. Check the connection, then retry or clear the saved login.');
      }
    } finally {
      if (current === attempt.current) setRestoring(false);
    }
  }, [commitUser]);

  useEffect(() => {
    client.setSessionExpiredHandler(() => {
      attempt.current++;
      cache.clear();
      commitUser(null);
      setError('Your session has expired. Please sign in again.');
      setRestoring(false);
    });
    void restore();
    return () => client.setSessionExpiredHandler(null);
  }, [restore, cache, commitUser]);

  useEffect(() => {
    const subscription = AppState.addEventListener('change', state => {
      if (state !== 'active' || !userRef.current) return;
      const current = attempt.current;
      void auth.me().then(value => {
        if (attempt.current !== current) return;
        if (!canManageService(value.role)) {
          cache.clear();
          commitUser(null);
          setError('Your access has changed. Please sign in again.');
          return;
        }
        if (value.role !== userRef.current?.role) cache.clear();
        commitUser(value);
        void cache.invalidateQueries();
      }, cause => {
        if (attempt.current === current) setError(failureMessage(cause));
      });
    });
    return () => subscription.remove();
  }, [cache, commitUser]);

  async function signIn(email: string, password: string) {
    const current = ++attempt.current;
    setError(null);
    cache.clear();
    const mobility = await auth.resolveStaffMobility(email, password);
    const value = await auth.login(email, password, { accountType: 'STAFF', mobilityId: mobility.id });
    if (current !== attempt.current) return;
    if (!canManageService(value.role)) {
      await tokens.clearTokens();
      throw new Error('This build is for staff accounts.');
    }
    commitUser(value);
  }
  async function signOut() {
    attempt.current++;
    const refresh = tokens.getRefreshToken();
    cache.clear();
    commitUser(null);
    setError(null);
    try {
      await auth.logout(refresh);
    } catch {
      setError('Could not clear the saved login from secure storage. Retry clearing it before closing the app.');
    }
  }
  return <Context.Provider value={{ user, restoring, error, restore, signIn, signOut }}>{children}</Context.Provider>;
}
export function useSession() {
  const session = useContext(Context);
  if (!session) throw new Error('SessionProvider is required');
  return session;
}
