/** How long the "press back again to exit" hint stays armed. */
export const EXIT_WINDOW_MS = 2_000;

/**
 * Android back on the rider's home tab should not drop them out of the app on
 * a stray swipe. The first press arms the guard and asks the caller to show a
 * hint; a second press inside the window lets the app close.
 */
export function createExitGuard(now: () => number = Date.now, windowMs = EXIT_WINDOW_MS) {
  let armedAt: number | null = null;
  return {
    press(): 'hint' | 'exit' {
      const at = now();
      if (armedAt !== null && at - armedAt <= windowMs) {
        armedAt = null;
        return 'exit';
      }
      armedAt = at;
      return 'hint';
    },
  };
}
