import { useEffect, useRef } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { useToast } from '../app/toastContext';

/** Consume the confirmation once, even if the user refreshes or returns to this page. */
export function ArrivalNotice() {
  const location = useLocation();
  const navigate = useNavigate();
  const notify = useToast();
  const handled = useRef<string | null>(null);

  useEffect(() => {
    const state = location.state as ({ notice?: unknown } & Record<string, unknown>) | null;
    if (typeof state?.notice !== 'string' || handled.current === location.key) return;
    handled.current = location.key;
    const { notice, ...rest } = state;
    notify(notice);
    void navigate({ pathname: location.pathname, search: location.search, hash: location.hash }, {
      replace: true,
      state: Object.keys(rest).length ? rest : null,
    });
  }, [location, navigate, notify]);

  return null;
}
