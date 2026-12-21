/**
 * Phones do not report the keyboard's Caps Lock state to apps, so the rider app
 * infers it from the text: several letters, every one of them a capital. Digits
 * and symbols are ignored, and scripts without case never trigger it. It is a
 * hint, never a validation error — a registration typed in capitals is valid.
 */
export const CAPS_LOCK_HINT = 'Caps Lock may be on.';

export function capsLockLikely(value: string, minLetters = 3): boolean {
  const letters = Array.from(value).filter(char => char.toLowerCase() !== char.toUpperCase());
  return letters.length >= minLetters && letters.every(char => char === char.toUpperCase());
}
