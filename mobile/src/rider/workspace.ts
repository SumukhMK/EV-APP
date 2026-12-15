import { useQuery } from '@tanstack/react-query';
import { riderWorkspace } from '../api';
import { useSession } from '../session/SessionProvider';
import { hasRiderAccess } from '../session/access';
import { openVehicleTicket } from './serviceAvailability';

export const riderWorkspaceKey = ['rider-workspace'] as const;
export function useRiderWorkspace({ watchServiceStatus = false } = {}) {
  const { user } = useSession();
  return useQuery({ queryKey: [...riderWorkspaceKey, user?.id], queryFn: riderWorkspace.getWorkspace,
    enabled: hasRiderAccess(user?.role),
    refetchInterval: query => watchServiceStatus && query.state.data && !query.state.error && openVehicleTicket(query.state.data) ? 15_000 : false });
}
