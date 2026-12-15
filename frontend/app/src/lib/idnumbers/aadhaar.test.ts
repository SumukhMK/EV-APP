import { describe, expect, it } from 'vitest';
import { aadhaarDigitsOnly, aadhaarLast4, isValidAadhaar } from './aadhaar';

describe('isValidAadhaar', () => {
  it.each(['234567890124', '498765432102', '987654321096', '876543210988'])('accepts %s', (n) => {
    expect(isValidAadhaar(n)).toBe(true);
  });

  it('rejects a number one digit off', () => {
    expect(isValidAadhaar('234567890125')).toBe(false);
  });

  it('rejects a leading 0 or 1 even with a good check digit', () => {
    expect(isValidAadhaar('034567890124')).toBe(false);
    expect(isValidAadhaar('134567890124')).toBe(false);
  });

  it('rejects wrong length and non-digits', () => {
    expect(isValidAadhaar('23456789012')).toBe(false);
    expect(isValidAadhaar('2345678901245')).toBe(false);
    expect(isValidAadhaar('23456789012a')).toBe(false);
    expect(isValidAadhaar('')).toBe(false);
  });
});

describe('aadhaarLast4 and aadhaarDigitsOnly', () => {
  it('keeps only the last four digits', () => {
    expect(aadhaarLast4('234567890124')).toBe('0124');
    expect(aadhaarLast4('12')).toBe('12');
  });

  it('drops spaces and other characters', () => {
    expect(aadhaarDigitsOnly('2345 6789 0124')).toBe('234567890124');
    expect(aadhaarDigitsOnly('')).toBe('');
  });
});
