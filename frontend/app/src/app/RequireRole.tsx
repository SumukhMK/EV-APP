import type { ReactNode } from 'react';
import Button from '@mui/material/Button';
import { Link, useLocation } from 'react-router-dom';
import { EmptyState } from '../components/EmptyState';
import { USER_ROLE_LABEL } from '../lib/labels';
import { rolesForPath } from './nav';
import { useSession } from './sessionContext';

export function RequireRole({ children }: { children: ReactNode }) {
  const { user } = useSession();
  const { pathname } = useLocation();

  const allowed = rolesForPath(pathname);
  if (allowed.includes(user.roleKey)) return children;

  return (
    <EmptyState
      title="Not available for your role"
      description={`This screen is not part of what a ${USER_ROLE_LABEL[user.roleKey].toLowerCase()} does. If you need it, ask an administrator to change your role.`}
      action={
        <Button component={Link} to={user.roleKey === 'RIDER' ? '/rider/home' : '/dashboard'} variant="outlined">
          {user.roleKey === 'RIDER' ? 'Back to rider home' : 'Back to dashboard'}
        </Button>
      }
    />
  );
}
