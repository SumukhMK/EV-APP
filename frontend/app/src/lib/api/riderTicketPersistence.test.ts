import { afterEach, expect, it, vi } from 'vitest';

afterEach(() => {
  sessionStorage.clear();
  vi.resetModules();
});

it.each(['RSA', 'SERVICE'] as const)('keeps the same %s card after reloading the demo', async (type) => {
  const { submitDemoTicket, getDemoWorkspace } = await import('./riderWorkspace.mock');
  const request = { type, issue: 'Flat rear tyre', damage: 'MINOR' as const, location: 'North gate' };
  await submitDemoTicket(request);
  const before = await getDemoWorkspace();
  const card = before.tickets.find((ticket) => ticket.issue === request.issue);
  expect(card).toBeDefined();

  vi.resetModules();
  const reloaded = await import('./riderWorkspace.mock');
  const after = await reloaded.getDemoWorkspace();
  expect(after.tickets.filter((ticket) => ticket.id === card!.id)).toEqual([card]);
  expect(after.events).toContainEqual({ ticket: card!.id, stage: 'ASSESSMENT', at: card!.opened });
  await expect(reloaded.submitDemoTicket(request)).rejects.toMatchObject({ status: 409 });
});
