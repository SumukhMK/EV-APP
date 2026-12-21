import { useEffect, useState } from 'react';
import Box from '@mui/material/Box';

/** Inputs whose text a stuck Caps Lock would silently change. */
const TEXT_INPUT_TYPES = new Set(['text', 'password', 'email', 'search', 'tel', 'url', '']);

function isTextEntry(element: Element | null): element is HTMLElement {
  if (element instanceof HTMLTextAreaElement) return !element.readOnly && !element.disabled;
  if (element instanceof HTMLInputElement) {
    return TEXT_INPUT_TYPES.has(element.type) && !element.readOnly && !element.disabled;
  }
  return element instanceof HTMLElement && element.isContentEditable;
}

interface Anchor { field: HTMLElement; top: number; left: number }
const visuallyHidden = {
  position: 'absolute', width: 1, height: 1, margin: -1, padding: 0, border: 0,
  overflow: 'hidden', clip: 'rect(0 0 0 0)', whiteSpace: 'nowrap',
} as const;

/**
 * One app-wide Caps Lock warning, shown under whichever text field has focus.
 *
 * Mounted once at the root, it covers every field — sign-in, dialogs, filters
 * and forms — without each form wiring its own check. The browser reports the
 * real lock state on every key and pointer event, so the warning appears as
 * soon as the rider or operator types or clicks into a field, and leaves as
 * soon as Caps Lock is released or focus leaves the field. A fixed box placed
 * from the field's rectangle keeps the first-paint bundle free of a popper.
 */
export function CapsLockNotice() {
  const [capsLock, setCapsLock] = useState(false);
  const [field, setField] = useState<HTMLElement | null>(null);
  const [anchor, setAnchor] = useState<Anchor | null>(null);

  useEffect(() => {
    const read = (event: KeyboardEvent | MouseEvent) => {
      // Autofill and synthetic events can arrive without the method.
      if (typeof event.getModifierState === 'function') setCapsLock(event.getModifierState('CapsLock'));
    };
    const focusIn = () => setField(isTextEntry(document.activeElement) ? document.activeElement : null);
    const focusOut = (event: FocusEvent) => {
      const next = event.relatedTarget instanceof Element ? event.relatedTarget : null;
      setField(isTextEntry(next) ? next : null);
    };
    document.addEventListener('keydown', read, true);
    document.addEventListener('keyup', read, true);
    document.addEventListener('mousedown', read, true);
    document.addEventListener('focusin', focusIn, true);
    document.addEventListener('focusout', focusOut, true);
    focusIn();
    return () => {
      document.removeEventListener('keydown', read, true);
      document.removeEventListener('keyup', read, true);
      document.removeEventListener('mousedown', read, true);
      document.removeEventListener('focusin', focusIn, true);
      document.removeEventListener('focusout', focusOut, true);
    };
  }, []);

  const visible = capsLock && field !== null;
  useEffect(() => {
    if (!visible || !field) return;
    const place = () => {
      const rect = field.getBoundingClientRect();
      setAnchor({ field, top: rect.bottom + 4, left: rect.left });
    };
    place();
    window.addEventListener('scroll', place, true);
    window.addEventListener('resize', place);
    return () => {
      window.removeEventListener('scroll', place, true);
      window.removeEventListener('resize', place);
    };
  }, [visible, field]);

  return (
    <>
      {/* Announced once for screen readers; the visible tag below is decorative. */}
      <Box role="status" aria-live="polite" sx={visuallyHidden}>{visible ? 'Caps Lock is on' : ''}</Box>
      {/* A position measured for another field is never shown. */}
      {visible && anchor?.field === field && (
        <Box
          aria-hidden
          data-testid="caps-lock-notice"
          sx={(theme) => ({
            position: 'fixed', top: anchor.top, left: anchor.left, zIndex: theme.zIndex.tooltip,
            px: 1.5, py: 0.5, borderRadius: 1, pointerEvents: 'none',
            typography: 'caption', fontWeight: 600,
            bgcolor: 'warning.main', color: 'warning.contrastText', boxShadow: 2,
          })}
        >
          Caps Lock is on
        </Box>
      )}
    </>
  );
}
