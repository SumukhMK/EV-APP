/**
 * The rules an Aadhaar number must satisfy before it is worth storing.
 *
 * Mirrors the backend's AadhaarNumber: UIDAI appends a Verhoeff check digit
 * and never issues numbers starting 0 or 1, so a 12-digit string that merely
 * looks right is not enough. Pure functions only — no React, MUI or DOM — so
 * this folder can move to the shared package.
 */

/** Verhoeff multiplication table. */
const D: readonly (readonly number[])[] = [
  [0, 1, 2, 3, 4, 5, 6, 7, 8, 9],
  [1, 2, 3, 4, 0, 6, 7, 8, 9, 5],
  [2, 3, 4, 0, 1, 7, 8, 9, 5, 6],
  [3, 4, 0, 1, 2, 8, 9, 5, 6, 7],
  [4, 0, 1, 2, 3, 9, 5, 6, 7, 8],
  [5, 9, 8, 7, 6, 0, 4, 3, 2, 1],
  [6, 5, 9, 8, 7, 1, 0, 4, 3, 2],
  [7, 6, 5, 9, 8, 2, 1, 0, 4, 3],
  [8, 7, 6, 5, 9, 3, 2, 1, 0, 4],
  [9, 8, 7, 6, 5, 4, 3, 2, 1, 0],
];

/** Verhoeff permutation table. */
const P: readonly (readonly number[])[] = [
  [0, 1, 2, 3, 4, 5, 6, 7, 8, 9],
  [1, 5, 7, 6, 2, 8, 3, 0, 9, 4],
  [5, 8, 0, 3, 7, 9, 6, 1, 4, 2],
  [8, 9, 1, 6, 0, 4, 3, 5, 2, 7],
  [9, 4, 5, 3, 1, 2, 6, 8, 7, 0],
  [4, 2, 8, 6, 5, 7, 3, 9, 0, 1],
  [2, 7, 9, 3, 8, 0, 6, 4, 1, 5],
  [7, 0, 4, 6, 9, 1, 3, 2, 5, 8],
];

function verhoeffOk(digits: string): boolean {
  if (digits.length === 0 || !/^[0-9]+$/.test(digits)) return false;
  let c = 0;
  const n = digits.length;
  for (let i = 0; i < n; i++) {
    const digit = digits.charCodeAt(n - 1 - i) - 48;
    c = D[c][P[i % 8][digit]];
  }
  return c === 0;
}

/** Twelve digits, first digit 2-9, Verhoeff check digit correct. */
export function isValidAadhaar(digits: string): boolean {
  return /^[2-9][0-9]{11}$/.test(digits) && verhoeffOk(digits);
}

/** The last four digits, the only part safe to show or log. */
export function aadhaarLast4(digits: string): string {
  return digits.length <= 4 ? digits : digits.slice(-4);
}

/** Drops everything that is not a digit, so "2345 6789 0124" reads as typed on the card. */
export function aadhaarDigitsOnly(raw: string): string {
  return raw.replace(/\D/g, '');
}
