/** An account switch must not publish a late receipt response from the old rider. */
export async function shareForCurrentSession<T>(options: {
  currentVersion(): number;
  read(): Promise<T>;
  share(data: T): Promise<void>;
}) {
  const version = options.currentVersion();
  const data = await options.read();
  if (version !== options.currentVersion()) throw new Error('Your session changed. Select the receipt again.');
  await options.share(data);
}

/** Both private stores must be cleared even when either cleanup fails. */
export async function clearPrivateSession(logout: () => Promise<void>, clearReceipts: () => void) {
  const results = await Promise.allSettled([
    Promise.resolve().then(logout),
    Promise.resolve().then(clearReceipts),
  ]);
  const failures = results.filter(result => result.status === 'rejected');
  if (failures.length) throw new AggregateError(failures.map(result => result.reason), 'Could not clear private session data.');
}
