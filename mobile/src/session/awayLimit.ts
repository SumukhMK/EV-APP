/**
 * Ends a rider session once the app has been closed or left for too long.
 *
 * The stamp records the last moment the rider was known to be in the app. It
 * is written on sign-in, whenever the app comes back within the limit, and as
 * the app leaves the foreground — on 'inactive' too, because iOS can kill an
 * app from the switcher without a later 'background' event. A missing stamp
 * beside a saved session (an older build, or a crash before any stamp was
 * written) counts as expired: the safe direction is one extra sign-in.
 */
export const AWAY_LIMIT_MS = 15 * 60_000;
/** Clocks that run backwards by more than this are treated as tampering. */
const CLOCK_SKEW_MS = 60_000;

export interface StampStorage {
  read(): Promise<string | null>;
  write(value: string): Promise<void>;
  remove(): Promise<void>;
}

export function createAwayTracker(storage: StampStorage, now: () => number = Date.now, limitMs = AWAY_LIMIT_MS) {
  return {
    /** Records that the rider is (or was just) in the app. */
    markSeen: () => storage.write(String(now())),
    clear: () => storage.remove(),
    async hasExpired(): Promise<boolean> {
      const stamp = Number(await storage.read());
      if (!Number.isFinite(stamp) || stamp <= 0) return true;
      const away = now() - stamp;
      return away > limitMs || away < -CLOCK_SKEW_MS;
    },
  };
}
export type AwayTracker = ReturnType<typeof createAwayTracker>;

export const awayMessage = 'You were away from the app for more than 15 minutes. Sign in again to continue.';
