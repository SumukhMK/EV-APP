import type { RiderWorkspaceData, TicketRequest } from '@fleetech/shared/api/riderWorkspace';
type AssignedServiceState = Pick<RiderWorkspaceData, 'tickets'> & {
  rider: Pick<RiderWorkspaceData['rider'], 'currentVehicleId'>;
};

/** Display the service status returned by the server; submission remains enforced there. */
export function openVehicleTicket(data: AssignedServiceState) {
  return data.tickets.find(ticket => ticket.vehicle === data.rider.currentVehicleId && ticket.status !== 'CLOSED');
}

/** A missing or malformed route type must never silently become a service request. */
export function requestKind(value: string | string[] | undefined): TicketRequest['type'] | null {
  const kind = Array.isArray(value) ? value.length === 1 ? value[0] : undefined : value;
  return kind === 'RSA' || kind === 'SERVICE' ? kind : null;
}

export function requestBlockedReason(data: AssignedServiceState): string | null {
  if (!data.rider.currentVehicleId) return 'Requests are available when a vehicle is assigned. Contact your fleet for help.';
  const ticket = openVehicleTicket(data);
  return ticket ? `Service job ${ticket.id} is still open. New requests will be available after your fleet clears and closes it.` : null;
}

export function requestService(data: AssignedServiceState, kind: TicketRequest['type'],
  notify: (message: string) => void, navigate: (kind: TicketRequest['type']) => void) {
  const blocked = requestBlockedReason(data);
  if (blocked) { notify(blocked); return; }
  navigate(kind);
}
