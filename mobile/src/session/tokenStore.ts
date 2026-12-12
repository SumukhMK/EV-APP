import type { TokenStore } from '@fleetech/shared/api/client';

export interface SecurePersistence {
  read(): Promise<string | null>;
  write(value: string): Promise<void>;
  remove(): Promise<void>;
}
interface NativeTokenStore extends TokenStore {
  hydrate(): Promise<void>;
  setTokens(access: string, refresh: string): Promise<void>;
  clearTokens(): Promise<void>;
}

/** Memory serves requests; a serialized secure-store queue persists rotating pairs. */
export function createTokenStore(storage: SecurePersistence) {
  let accessToken: string | null = null;
  let refreshToken: string | null = null;
  let version = 0;
  let queue: Promise<void> = Promise.resolve();
  function persist(operation: () => Promise<void>) {
    // Each caller receives its own failure. A failed write cannot block a later logout.
    queue = queue.then(operation, operation);
    return queue;
  }
  const store: NativeTokenStore = {
    getAccessToken: () => accessToken,
    getRefreshToken: () => refreshToken,
    currentSessionVersion: () => version,
    async hydrate() {
      const initialVersion = version;
      const value = await storage.read();
      if (version !== initialVersion || !value) return;
      const parsed: unknown = JSON.parse(value);
      if (!parsed || typeof parsed !== 'object' || !('accessToken' in parsed) || !('refreshToken' in parsed)
        || typeof parsed.accessToken !== 'string' || typeof parsed.refreshToken !== 'string'
        || !parsed.accessToken || !parsed.refreshToken) {
        throw new Error('The saved session is invalid. Clear it and sign in again.');
      }
      accessToken = parsed.accessToken;
      refreshToken = parsed.refreshToken;
    },
    async setTokens(access, refresh) {
      const atVersion = version;
      accessToken = access;
      refreshToken = refresh;
      try {
        await persist(() => storage.write(JSON.stringify({ accessToken: access, refreshToken: refresh })));
      } catch (error) {
        if (version === atVersion) {
          accessToken = null;
          refreshToken = null;
        }
        throw error;
      }
    },
    clearTokens() {
      version++;
      accessToken = null;
      refreshToken = null;
      return persist(() => storage.remove());
    },
  };
  return store;
}
