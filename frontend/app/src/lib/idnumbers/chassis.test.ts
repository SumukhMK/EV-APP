import { describe, expect, it } from 'vitest';
import { CHASSIS_PROBLEM_TEXT, checkChassis } from './chassis';

describe('checkChassis', () => {
  it('normalises and fixes letters VINs never use', () => {
    expect(checkChassis(' md2a-11cz5owc12345 ')).toEqual({
      value: 'MD2A11CZ50WC12345',
      changed: true,
      problems: ['FIXED_LETTERS'],
    });
  });

  it('leaves a clean VIN alone', () => {
    expect(checkChassis('MD2A11CZ5PWC12345')).toEqual({
      value: 'MD2A11CZ5PWC12345',
      changed: false,
      problems: [],
    });
  });

  it('flags length', () => {
    expect(checkChassis('MD2A11').problems).toContain('LENGTH');
  });

  it('flags odd characters', () => {
    expect(checkChassis('MD2A11CZ5PWC1234#').problems).toContain('CHARACTERS');
  });

  it('orders problems fixed letters, length, characters', () => {
    expect(checkChassis('io#').problems).toEqual(['FIXED_LETTERS', 'LENGTH', 'CHARACTERS']);
  });

  it('treats empty input as a length problem', () => {
    expect(checkChassis('').problems).toEqual(['LENGTH']);
  });

  it('has a sentence for every problem', () => {
    expect(CHASSIS_PROBLEM_TEXT.FIXED_LETTERS).toBe('Chassis numbers never use I, O or Q');
    expect(CHASSIS_PROBLEM_TEXT.LENGTH).toBe('A chassis number has 17 characters');
    expect(CHASSIS_PROBLEM_TEXT.CHARACTERS).toBe('Only letters and digits');
  });
});
