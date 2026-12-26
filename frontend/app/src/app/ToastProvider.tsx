import { lazy, Suspense, useCallback, useRef, useState, type ReactNode } from 'react';
import { ToastContext, type ToastOptions } from './toastContext';

const Toast = lazy(() => import('../components/Toast'));

export function ToastProvider({ children }: { children: ReactNode }) {
  const [queue, setQueue] = useState<Array<ToastOptions & { message: string; id: number }>>([]);
  const nextId = useRef(0);
  const notify = useCallback((message: string, options?: ToastOptions) => {
    const notice = { ...options, message, id: ++nextId.current };
    setQueue((current) => [...current, notice]);
  }, []);
  const active = queue[0];

  return (
    <ToastContext.Provider value={notify}>
      {children}
      {active && (
        <Suspense fallback={null}>
          <Toast key={active.id} notice={active} onDismiss={() => {
            setQueue((current) => current.filter(({ id }) => id !== active.id));
            active.onDismiss?.();
          }} />
        </Suspense>
      )}
    </ToastContext.Provider>
  );
}
