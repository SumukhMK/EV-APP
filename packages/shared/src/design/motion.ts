/** Shared validation cue; each renderer respects its platform's reduced-motion setting. */
export const validationShake = { distance: 6, durationMs: 400, offsets: [0, -1, 1, -1, 1, 0] } as const;
