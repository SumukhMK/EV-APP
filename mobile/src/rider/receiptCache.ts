/** Deduplicates receipt reads within one authenticated session. */
export function createReceiptCache<T>(currentVersion: () => number, load: (id: string) => Promise<T>) {
  const entries = new Map<string, Promise<T>>();
  return {
    clear() { entries.clear(); },
    get(id: string): Promise<T> {
      const version = currentVersion();
      const key = `${version}:${id}`;
      const existing = entries.get(key);
      if (existing) return existing;
      const pending = load(id).then(value => {
        if (version !== currentVersion()) throw new Error('Your session changed. Select the receipt again.');
        return value;
      }).catch(error => { if (entries.get(key) === pending) entries.delete(key); throw error; });
      entries.set(key, pending);
      return pending;
    },
  };
}
