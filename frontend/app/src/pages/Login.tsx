import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import VisibilityOffOutlined from '@mui/icons-material/VisibilityOffOutlined';
import VisibilityOutlined from '@mui/icons-material/VisibilityOutlined';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import IconButton from '@mui/material/IconButton';
import InputAdornment from '@mui/material/InputAdornment';
import Paper from '@mui/material/Paper';
import MenuItem from '@mui/material/MenuItem';
import Tab from '@mui/material/Tab';
import Tabs from '@mui/material/Tabs';
import {
  fleetByDomain,
  listMobilities,
  resolveStaffMobility,
  type LoginAccount,
  type Mobility,
} from '../lib/api/auth';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { Mono } from '../components/Mono';
import { useSession } from '../app/sessionContext';
import { ApiError } from '../lib/api/client';
import { base, neutral } from '../theme/tokens';

/**
 * The account determines the role after authentication.
 *
 * The fleet follows the email: once the address looks complete, its domain is
 * looked up. A known domain fills the fleet in and locks it — the server only
 * ever accepts a staff member's own fleet anyway, so a choice there would be
 * a trap. An unknown domain leaves the picker active and required, filled
 * from the public fleet list; submitting without one shakes the field instead
 * of silently guessing.
 *
 * Every failure the API can answer with gets its own line, so the user knows
 * which of the four it was: a field the server rejected (422, attached to the
 * input), bad credentials (401), a server that broke (5xx), or a server that
 * could not be reached at all (network error or timeout). The 401 message is
 * the backend's own, verbatim — it deliberately says the same thing for an
 * unknown email, a wrong password, a disabled account and a suspended tenant,
 * so a stranger cannot tell which one it was.
 */
export function Login() {
  const { signIn, tenant } = useSession();
  const [accountType, setAccountType] = useState<LoginAccount['accountType']>('RIDER');
  const [mobility, setMobility] = useState<Mobility | null>(null);
  const [fleetLocked, setFleetLocked] = useState(false);
  const fleets = useQuery({
    queryKey: ['login-mobilities'],
    enabled: accountType === 'STAFF',
    retry: false,
    queryFn: async () => {
      const options: Mobility[] = [];
      for (let page = 0; ; page++) {
        const result = await listMobilities(page);
        options.push(...result.content);
        if (result.last) return options;
      }
    },
  });
  const fleetOptions = fleets.data ?? [];
  const [fleetShake, setFleetShake] = useState(false);
  const lookup = useRef<Promise<Mobility> | null>(null);
  const domainLookup = useRef<Promise<Mobility | null> | null>(null);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<{ email?: string; password?: string }>({});
  const [pending, setPending] = useState(false);
  // The eye shows the password for two seconds and hides it again — long
  // enough to check a mistyped character, short enough that a shoulder-surfer
  // cannot read the whole thing off the screen.
  const [reveal, setReveal] = useState(false);
  const revealTimer = useRef<number | undefined>(undefined);
  useEffect(() => () => window.clearTimeout(revealTimer.current), []);

  function clearMobility(keepSelection = false) {
    if (!keepSelection || fleetLocked || lookup.current) setMobility(null);
    lookup.current = null;
    domainLookup.current = null;
    setFleetLocked(false);
    setError(null);
  }

  function checkMobility(emailValue: string, passwordValue: string) {
    if (lookup.current) return lookup.current;
    const result = resolveStaffMobility(emailValue, passwordValue);
    lookup.current = result;
    void result.then(value => {
      if (lookup.current === result) setMobility(value);
    }, () => {
      if (lookup.current === result) lookup.current = null;
    });
    return result;
  }

  /**
   * Resolves the fleet from the email's domain. A hit locks the field; a miss
   * (or a lookup that failed) leaves the picker active, loaded from the
   * public fleet list.
   */
  function resolveFleetByEmail(emailValue: string) {
    const at = emailValue.lastIndexOf('@');
    if (at < 1 || at === emailValue.length - 1) return;
    const domain = emailValue.slice(at + 1).trim().toLowerCase();
    if (!domainLookup.current) {
      const result = fleetByDomain(domain);
      domainLookup.current = result;
      void result.then(value => {
        if (domainLookup.current !== result) return;
        if (value) {
          setMobility(value);
          setFleetLocked(true);
        } else {
          setFleetLocked(false);
        }
      }, () => {
        if (domainLookup.current === result) domainLookup.current = null;
      });
    }
  }

  useEffect(() => {
    if (accountType !== 'STAFF') return;
    const timer = window.setTimeout(() => resolveFleetByEmail(email), 500);
    return () => window.clearTimeout(timer);
  }, [accountType, email]);

  useEffect(() => {
    if (accountType !== 'STAFF' || !email.trim() || !password) return;
    const timer = window.setTimeout(() => {
      void checkMobility(email, password);
    }, 800);
    return () => window.clearTimeout(timer);
  }, [accountType, email, password]);

  const toggleReveal = () => {
    window.clearTimeout(revealTimer.current);
    if (reveal) {
      setReveal(false);
    } else {
      setReveal(true);
      revealTimer.current = window.setTimeout(() => setReveal(false), 2000);
    }
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (pending) return;
    if (accountType === 'STAFF' && !mobility) {
      // The fleet is required and unknown — shake the picker, keep the
      // button live, and let the user choose.
      setFleetShake(true);
      window.setTimeout(() => setFleetShake(false), 500);
      window.setTimeout(() => {
        document.querySelector<HTMLElement>('form [role="combobox"][aria-invalid="true"]')?.focus();
      }, 0);
      return;
    }
    setPending(true);
    setError(null);
    setFieldErrors({});
    try {
      const selection = accountType === 'STAFF'
        ? { accountType, mobilityId: (mobility ?? await checkMobility(email, password)).id }
        : { accountType };
      await signIn(email, password, selection);
    } catch (err) {
      if (err instanceof ApiError && err.field) {
        // 422: the server named the field that failed. Attach it there.
        setFieldErrors((prev) => ({ ...prev, [err.field as 'email' | 'password']: err.message }));
      } else if (err instanceof ApiError && err.status === 401) {
        setError(err.message);
      } else if (err instanceof ApiError && err.status >= 500) {
        setError('The server hit a problem. Please try again in a moment.');
      } else if (err instanceof ApiError) {
        setError(err.message);
      } else if (err instanceof DOMException && err.name === 'AbortError') {
        setError('The server took too long to respond. Please try again.');
      } else {
        setError('Cannot reach the server. Check your connection and try again.');
      }
      setPending(false);
    }
  };

  return (
    <Box
      sx={{
        minHeight: '100vh',
        display: 'grid',
        placeItems: 'center',
        bgcolor: 'background.default',
        px: 4,
      }}
    >
      <Box component="form" onSubmit={submit} noValidate sx={{ width: '100%', maxWidth: 392, display: 'flex', flexDirection: 'column', gap: 5.5 }}>
        <Box>
          <Mono sx={{ fontSize: 10, letterSpacing: '0.16em', textTransform: 'uppercase', color: neutral[500] }}>
            e-Connects
          </Mono>
          <Typography variant="h3" sx={{ mt: 1 }}>
            FleeTech <Box component="span" sx={{ color: base.accent }}>OS</Box>
          </Typography>
          <Typography sx={{ fontSize: 13, color: neutral[400], mt: 1 }}>
            {tenant || 'FleeTech'} · Bengaluru
          </Typography>
        </Box>

        <Paper sx={{ p: 6, display: 'flex', flexDirection: 'column', gap: 3.5 }}>
          {error && (
            <Alert severity="error" sx={{ fontSize: 13 }}>
              {error}
            </Alert>
          )}
          <Tabs aria-label="Sign in as" variant="fullWidth" value={accountType} onChange={(_, selected: LoginAccount['accountType']) => {
            setAccountType(selected);
            clearMobility();
            setEmail('');
            setPassword('');
            setReveal(false);
            setFieldErrors({});
          }}>
            <Tab label="Rider" value="RIDER" disabled={pending} />
            <Tab label="Staff" value="STAFF" disabled={pending} />
          </Tabs>
          {accountType === 'STAFF' && (
            <Box sx={{
              animation: fleetShake && !mobility ? 'fleet-shake 0.4s ease' : undefined,
              '@keyframes fleet-shake': {
                '0%, 100%': { transform: 'translateX(0)' },
                '20%, 60%': { transform: 'translateX(-6px)' },
                '40%, 80%': { transform: 'translateX(6px)' },
              },
            }}>
              <TextField select required label="Mobility" value={mobility?.id ?? ''} fullWidth
                disabled={fleetLocked || pending}
                onChange={(e) => {
                  const next = fleetOptions.find(option => option.id === e.target.value);
                  if (next) setMobility(next);
                }}
                error={fleetShake && !mobility}
                helperText={fleetLocked
                  ? 'Matched from your email domain.'
                  : mobility
                    ? undefined
                    : 'Pick your fleet or enter your work email.'}>
                {(fleetLocked && mobility
                  ? [mobility]
                  : fleetOptions.length
                    ? fleetOptions
                    : mobility
                      ? [mobility]
                      : []
                ).map(option => (
                  <MenuItem key={option.id} value={option.id}>{option.name}</MenuItem>
                ))}
                {!(fleetLocked && mobility) && !fleetOptions.length && !mobility && (
                  <MenuItem value="" disabled>{fleets.isLoading ? 'Loading fleets...' : fleets.isError ? 'Could not load fleets' : 'No fleets available'}</MenuItem>
                )}
              </TextField>
              {fleets.isError && !mobility && (
                <Alert severity="error" action={<Button onClick={() => void fleets.refetch()}>Retry</Button>}>
                  Could not load fleets. Check your connection and try again.
                </Alert>
              )}
            </Box>
          )}
          <TextField
            required
            label="Email"
            type="email"
            value={email}
            onChange={(e) => {
              clearMobility(true);
              setEmail(e.target.value);
              if (fieldErrors.email) setFieldErrors((prev) => ({ ...prev, email: undefined }));
            }}
            disabled={pending}
            autoComplete="off"
            error={Boolean(fieldErrors.email)}
            helperText={fieldErrors.email}
          />
          <TextField
            required
            label="Password"
            type={reveal ? 'text' : 'password'}
            value={password}
            onChange={(e) => {
              lookup.current = null;
              setError(null);
              setPassword(e.target.value);
              if (fieldErrors.password) setFieldErrors((prev) => ({ ...prev, password: undefined }));
            }}
            disabled={pending}
            autoComplete="off"
            error={Boolean(fieldErrors.password)}
            helperText={fieldErrors.password}
            slotProps={{
              input: {
                endAdornment: (
                  <InputAdornment position="end">
                    <IconButton
                      size="small"
                      aria-label={reveal ? 'Hide password' : 'Show password'}
                      onClick={toggleReveal}
                    >
                      {reveal ? (
                        <VisibilityOffOutlined sx={{ fontSize: 18 }} />
                      ) : (
                        <VisibilityOutlined sx={{ fontSize: 18 }} />
                      )}
                    </IconButton>
                  </InputAdornment>
                ),
              },
            }}
          />
          <Button type="submit" fullWidth disabled={pending} sx={{ mt: 1 }}>
            {pending ? 'Signing in…' : 'Sign in'}
          </Button>
        </Paper>

        <Typography sx={{ fontSize: 12, color: neutral[600], textAlign: 'center' }}>
          Accounts are created by your administrator.
        </Typography>
      </Box>
    </Box>
  );
}
