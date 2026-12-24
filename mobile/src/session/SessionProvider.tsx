import { createContext, useCallback, useContext, useEffect, useRef, useState, type PropsWithChildren } from 'react';
import { Alert, AppState, Platform } from 'react-native';
import { useQueryClient } from '@tanstack/react-query';
import type { AuthUser } from '@fleetech/shared/api/auth';
import { ApiError } from '@fleetech/shared/api/client';
import { failureMessage } from '@fleetech/shared/api/failure';
import { hasRiderAccess, mobileLoginAccount } from './access';
import { awayMessage } from './awayLimit';
import { requestForegroundPermissionsAsync, getForegroundPermissionsAsync } from 'expo-location';
import { clearReceiptCache, prepareReceiptFolder, setReceiptOwner } from '../rider/receipts';
import { clearPrivateSession } from '../rider/receiptLifecycle';
import { auth, away, client, tokens } from '../api';
import { configurationError } from '../config';

interface Session {
  user: AuthUser | null;
  restoring: boolean;
  error: string | null;
  /** Why a session ended normally (time away), shown without retry or recovery actions. */
  notice: string | null;
  restore(): Promise<void>;
  signIn(email: string, password: string): Promise<void>;
  signOut(): Promise<void>;
}
const Context = createContext<Session | null>(null);
const cleanupFailure = 'Could not clear private session data. Clear the saved login before closing the app.';
/**
 * A failed stamp write only makes the next resume look older than it was,
 * which ends the session sooner: the safe direction, so it is not surfaced.
 */
function stampSeen() { void away.markSeen().catch(() => undefined); }
function sameUser(a: AuthUser | null, b: AuthUser) { return !!a && JSON.stringify(a) === JSON.stringify(b); }

export function SessionProvider({ children }: PropsWithChildren) {
  const cache = useQueryClient();
  const [user, setUser] = useState<AuthUser | null>(null);
  const [restoring, setRestoring] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const userRef = useRef<AuthUser | null>(null);
  const attempt = useRef(0);
  const commitUser = useCallback((value: AuthUser | null) => {
    userRef.current = value;
    setUser(value);
  }, []);
  /** Ends a live session for a reason the rider must read on the sign-in screen. */
  const endSession = useCallback((message: string, kind: 'notice' | 'error') => {
    attempt.current++;
    const refresh = tokens.getRefreshToken();
    cache.clear();
    commitUser(null);
    if (kind === 'notice') { setNotice(message); setError(null); } else setError(message);
    void Promise.all([clearPrivateSession(() => auth.logout(refresh), clearReceiptCache), away.clear()])
      .catch(() => setError(cleanupFailure));
  }, [cache, commitUser]);

  const restore = useCallback(async () => {
    const current = ++attempt.current;
    setRestoring(true);
    setError(null);
    setNotice(null);
    try {
      if (configurationError) return;
      await tokens.hydrate();
      if (!tokens.getRefreshToken()) return;
      if (await away.hasExpired()) {
        if (current !== attempt.current) return;
        cache.clear();
        await Promise.all([clearPrivateSession(() => auth.logout(tokens.getRefreshToken()), clearReceiptCache), away.clear()]);
        setNotice(awayMessage);
        return;
      }
      const restored = await auth.me();
      if (current !== attempt.current) return;
      if (!hasRiderAccess(restored.role)) {
        cache.clear();
        await clearPrivateSession(() => auth.logout(tokens.getRefreshToken()), clearReceiptCache);
        setError('This app is for riders. Sign in with your rider account.');
        return;
      }
      stampSeen();
      setReceiptOwner(restored.id);
      commitUser(restored);
    } catch (cause) {
      if (current === attempt.current) {
        setError(cause instanceof ApiError ? failureMessage(cause)
          : 'Could not restore your session. Check the connection, then retry or clear the saved login.');
      }
    } finally {
      if (current === attempt.current) setRestoring(false);
    }
  }, [commitUser, cache]);

  useEffect(() => {
    client.setSessionExpiredHandler(() => {
      attempt.current++;
      cache.clear();
      commitUser(null);
      void away.clear().catch(() => undefined);
      try { clearReceiptCache(); } catch { setError('Your session has expired. Cached receipts could not be removed. Clear the saved login to retry.'); setRestoring(false); return; }
      setError('Your session has expired. Please sign in again.');
      setRestoring(false);
    });
    void restore();
    return () => client.setSessionExpiredHandler(null);
  }, [restore, cache, commitUser]);

  useEffect(() => {
    const subscription = AppState.addEventListener('change', state => {
      if (!userRef.current) return;
      // Stamped on every exit, 'inactive' included: iOS can kill the app from
      // the switcher without a later 'background' event.
      if (state !== 'active') { stampSeen(); return; }
      const current = attempt.current;
      // An unreadable stamp cannot prove the rider was away briefly, so it ends the session.
      void away.hasExpired().catch(() => true).then(async expired => {
        if (attempt.current !== current) return;
        if (expired) { endSession(awayMessage, 'notice'); return; }
        stampSeen();
        // Data refreshes once through React Query's focus handling (app/_layout.tsx);
        // this check only confirms the account may still use the rider app.
        const value = await auth.me();
        if (attempt.current !== current) return;
        if (!hasRiderAccess(value.role)) { endSession('Your access has changed. Please sign in again.', 'error'); return; }
        if (value.role !== userRef.current?.role) cache.clear();
        if (!sameUser(userRef.current, value)) commitUser(value);
      }).catch(cause => {
        if (attempt.current === current) setError(failureMessage(cause));
      });
    });
    return () => subscription.remove();
  }, [cache, commitUser, endSession]);

  async function signIn(email: string, password: string) {
    const current = ++attempt.current;
    setError(null);
    setNotice(null);
    cache.clear();
    clearReceiptCache();
    const value = await auth.login(email, password, mobileLoginAccount);
    if (current !== attempt.current) return;
    if (!hasRiderAccess(value.role)) {
      await clearPrivateSession(() => auth.logout(tokens.getRefreshToken()), clearReceiptCache);
      throw new Error('Sign in with your rider account.');
    }
    stampSeen();
    setReceiptOwner(value.id);
    commitUser(value);
    if (Platform.OS === 'android') {
      try {
        const permission = await getForegroundPermissionsAsync();
        if (permission.status === 'undetermined') await requestForegroundPermissionsAsync();
      } catch {
        if (current === attempt.current) Alert.alert('Location unavailable', 'You can enter a service address manually.');
      }
      if (current !== attempt.current) return;
      try {
        await prepareReceiptFolder();
      } catch {
        if (current === attempt.current) Alert.alert('Receipt folder unavailable', 'Choose a folder when downloading your next receipt.');
      }
    }
  }
  async function signOut() {
    attempt.current++;
    const refresh = tokens.getRefreshToken();
    cache.clear();
    commitUser(null);
    setError(null);
    try {
      await Promise.all([clearPrivateSession(() => auth.logout(refresh), clearReceiptCache), away.clear()]);
    } catch {
      setError('Could not clear private session data. Retry clearing the saved login before closing the app.');
    }
  }
  return <Context.Provider value={{ user, restoring, error, notice, restore, signIn, signOut }}>{children}</Context.Provider>;
}
export function useSession() {
  const session = useContext(Context);
  if (!session) throw new Error('SessionProvider is required');
  return session;
}
