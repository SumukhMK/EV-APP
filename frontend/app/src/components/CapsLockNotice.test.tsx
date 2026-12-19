import { describe, expect, it } from 'vitest';
import { act, render, screen } from '@testing-library/react';
import { CapsLockNotice } from './CapsLockNotice';

function capsKey(target: Element, on: boolean) {
  const event = new KeyboardEvent('keydown', { key: 'A', bubbles: true });
  Object.defineProperty(event, 'getModifierState', { value: (key: string) => key === 'CapsLock' && on });
  act(() => { target.dispatchEvent(event); });
}

function setup() {
  render(<>
    <CapsLockNotice />
    <label>Password<input type="password" /></label>
    <label>Notes<textarea /></label>
    <label>Agree<input type="checkbox" /></label>
  </>);
  return {
    password: screen.getByLabelText('Password'),
    notes: screen.getByLabelText('Notes'),
    agree: screen.getByLabelText('Agree'),
  };
}

describe('CapsLockNotice', () => {
  it('warns under a focused text field while Caps Lock is on, and clears when it is released', () => {
    const { password } = setup();
    act(() => password.focus());
    capsKey(password, true);
    expect(screen.getByTestId('caps-lock-notice')).toHaveTextContent('Caps Lock is on');
    expect(screen.getByRole('status')).toHaveTextContent('Caps Lock is on');
    capsKey(password, false);
    expect(screen.queryByTestId('caps-lock-notice')).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('');
  });

  it('covers every text field and follows focus, but ignores non-text controls', () => {
    const { password, notes, agree } = setup();
    act(() => notes.focus());
    capsKey(notes, true);
    expect(screen.getByTestId('caps-lock-notice')).toBeInTheDocument();
    act(() => agree.focus());
    expect(screen.queryByTestId('caps-lock-notice')).not.toBeInTheDocument();
    act(() => password.focus());
    expect(screen.getByTestId('caps-lock-notice')).toBeInTheDocument();
    act(() => password.blur());
    expect(screen.queryByTestId('caps-lock-notice')).not.toBeInTheDocument();
  });
});
