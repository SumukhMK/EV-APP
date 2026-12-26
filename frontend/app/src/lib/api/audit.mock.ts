import type { AuditEvent, Page } from '../../types';
import { auditEvents } from '../../mocks/audit';
import { riderCharges } from '../../mocks/riderCharges';
import { serviceJobs } from '../../mocks/serviceJobs';
import { rupeesWithSymbol } from '../format';
import { depositMovements } from '../../mocks/riders';
import { delay, paginate } from './client';

export async function listAuditEvents(page = 0, size = 12): Promise<Page<AuditEvent>> {
  const depositEvents = Array.from(depositMovements, ([key, entry]): AuditEvent => ({
    id: `deposit-${entry.kind === 'REFUND' ? 'refund' : 'top-up'}:${key}`,
    occurredAt: entry.recordedAt,
    actor: 'Fleet admin',
    action: entry.kind === 'REFUND' ? 'Deposit refunded' : 'Deposit top-up recorded',
    entity: `Rider · ${entry.riderId}`,
    before: null,
    after: `${entry.kind === 'REFUND' ? 'Refunded' : 'Received'} ${rupeesWithSymbol(entry.amount)}`,
  }));
  const deductions = riderCharges
    .filter((charge) => charge.liability === 'DEPOSIT' && charge.status === 'SETTLED')
    .map((charge): AuditEvent => {
      const job = serviceJobs.find((entry) => entry.id === charge.serviceJobId);
      return {
        id: `deposit-deduction:${charge.riderId}:${charge.serviceJobId}`,
        occurredAt: job?.closedOn ?? charge.createdOn,
        actor: job?.activity.at(-1)?.actor ?? 'Unknown',
        action: 'Deposit deducted',
        entity: `Rider · ${charge.riderId}`,
        before: null,
        after: `Deducted ${rupeesWithSymbol(charge.amount)}`,
      };
    });
  const events = [...depositEvents, ...deductions, ...auditEvents].sort((a, b) => Date.parse(b.occurredAt) - Date.parse(a.occurredAt));
  return delay(paginate(events, page, size));
}
