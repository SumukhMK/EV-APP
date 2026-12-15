/**
 * Cleans up a chassis number read from a photo or typed by hand.
 *
 * Mirrors the backend's ChassisNumber. A chassis number (VIN) is 17
 * characters and never uses I, O or Q, because they are mistaken for 1 and 0.
 * When one turns up it is a misread, and the fix is mechanical. Pure
 * functions only — no React, MUI or DOM.
 */

export const CHASSIS_LENGTH = 17;

export type ChassisProblem = 'LENGTH' | 'CHARACTERS' | 'FIXED_LETTERS';

export type ChassisCheck = {
  value: string;
  changed: boolean;
  problems: ChassisProblem[];
};

export const CHASSIS_PROBLEM_TEXT: Record<ChassisProblem, string> = {
  LENGTH: 'A chassis number has 17 characters',
  CHARACTERS: 'Only letters and digits',
  FIXED_LETTERS: 'Chassis numbers never use I, O or Q',
};

// ASCII whitespace, to match the backend's regex (JS \s also covers Unicode spaces).
function strip(raw: string): string {
  return raw.toUpperCase().replace(/[ \t\n\v\f\r\-.]/g, '');
}

function fixLetters(s: string): string {
  return s.replace(/[OQ]/g, '0').replace(/I/g, '1');
}

/** The normalised value, whether it differs from the input, and what is still wrong with it. */
export function checkChassis(raw: string): ChassisCheck {
  const input = raw ?? '';
  const stripped = strip(input);
  const value = fixLetters(stripped);
  const problems: ChassisProblem[] = [];
  if (value !== stripped) problems.push('FIXED_LETTERS');
  if (value.length !== CHASSIS_LENGTH) problems.push('LENGTH');
  if (!/^[A-Z0-9]*$/.test(value)) problems.push('CHARACTERS');
  return { value, changed: value !== input, problems };
}
