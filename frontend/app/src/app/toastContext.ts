import { createContext, useContext } from 'react';

export type ToastOptions = {
  duration?: number;
  onDismiss?: () => void;
  action?: { label: string; run: () => void | Promise<void> };
};

export const ToastContext = createContext<(message: string, options?: ToastOptions) => void>(() => {});

export const useToast = () => useContext(ToastContext);
