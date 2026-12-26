import { useState } from 'react';
import { useSession } from './app/sessionContext';
import CssBaseline from '@mui/material/CssBaseline';
import { ThemeProvider } from '@mui/material/styles';
import { MutationCache, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { RouterProvider } from 'react-router-dom';
import { router } from './app/router';
import { SessionProvider } from './app/session';
import { theme } from './theme/theme';
import { CapsLockNotice } from './components/CapsLockNotice';
import { ToastProvider } from './app/ToastProvider';
import { useToast } from './app/toastContext';
import { ApiError } from './lib/api/client';

const makeClient = (notify: ReturnType<typeof useToast>) => new QueryClient({
  mutationCache: new MutationCache({
    onError: (error) => {
      if (error instanceof ApiError && error.field) return;
      notify(error instanceof Error ? error.message : 'Could not complete the operation.');
    },
  }),
  defaultOptions: {
    queries: {
      // A live desk has other people, other tabs and the API itself changing
      // the data. Within a tab every save invalidates what it touched; for
      // everything else, a screen refetches when you arrive at it and when
      // the tab comes back into focus. Five seconds of freshness stops rapid
      // back-and-forth navigation re-hitting the API for nothing.
      refetchOnWindowFocus: true,
      refetchOnMount: 'always',
      staleTime: 5_000,
      retry: 1,
    },
  },
});

function AccountRoutes() {
  const { user, signedIn } = useSession();
  return <ToastProvider key={signedIn ? user.email : 'anonymous'}><CachedRoutes /></ToastProvider>;
}

function CachedRoutes() {
  const notify = useToast();
  const [client] = useState(() => makeClient(notify));
  return <QueryClientProvider client={client}><RouterProvider router={router} /></QueryClientProvider>;
}

export default function App() {
  return (
    <ThemeProvider theme={theme} defaultMode="dark" modeStorageKey="fleetech-mode">
      <CssBaseline />
      <CapsLockNotice />
      <SessionProvider>
        <AccountRoutes />
      </SessionProvider>
    </ThemeProvider>
  );
}
