import { useQuery } from '@tanstack/react-query';
import { riderWorkspace } from '../api';
import { useSession } from '../session/SessionProvider';
import { hasRiderAccess } from '../session/access';

export const riderWorkspaceKey = ['rider-workspace'] as const;
export function useRiderWorkspace() {
  const { user } = useSession();
  return useQuery({ queryKey: [...riderWorkspaceKey, user?.id], queryFn: riderWorkspace.getWorkspace,
    enabled: hasRiderAccess(user?.role) });
}
