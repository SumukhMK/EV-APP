import { useRiderBack } from '../../src/navigation/androidBack';
import { useState } from 'react';
import { Pressable, View } from 'react-native';
import { paginate } from '@fleetech/shared/api/client';
import { readableRiderState } from '@fleetech/shared/riderPresentation';
import { formatDateTime } from '@fleetech/shared/format';
import { spacing as s, touchTarget } from '@fleetech/shared/design/metrics';
import { Badge, InfoRows, PageButtons, RiderPage, RiderPanel, ServiceActions } from '../../src/rider/components';
import { Label, useButtonOutline } from '../../src/components/ui';

export default function Service() {
  const outline = useButtonOutline();
  const [page, setPage] = useState(0);
  const [expanded, setExpanded] = useState<string | null>(null);
  useRiderBack('/(rider)/service', expanded ? () => setExpanded(null) : page > 0 ? () => setPage(page - 1) : undefined);
  return <RiderPage title="Service">{data => {
    const current = Math.min(page, Math.max(0, Math.ceil(data.tickets.length / 6) - 1));
    const tickets = paginate(data.tickets, current, 6);
    return <><ServiceActions data={data} /><RiderPanel title="Service tickets">
      {tickets.content.length ? tickets.content.map(ticket => <View key={ticket.id} style={{ gap: s.sm }}>
        <Pressable style={[outline, { padding: s.md, gap: s.sm, minHeight: touchTarget }]}
          accessibilityRole="button" accessibilityLabel={`Ticket ${ticket.id}`} accessibilityState={{ expanded: expanded === ticket.id }}
          onPress={() => setExpanded(expanded === ticket.id ? null : ticket.id)}>
          <Label>{ticket.id} · {ticket.issue || 'Vehicle service'}</Label><Badge label={readableRiderState(ticket.status)} tone={ticket.closed ? 'good' : 'accent'} />
        </Pressable>
        {expanded === ticket.id && <><InfoRows items={[{ label: 'Vehicle', value: ticket.vehicle },
          { label: 'Raised', value: formatDateTime(ticket.opened) }, ...(ticket.closed ? [{ label: 'Closed', value: formatDateTime(ticket.closed) }] : [])]} />
          <Label accessibilityRole="header">Service timeline</Label>
          {data.events.filter(event => event.ticket === ticket.id).map((event, index) => <Label key={`${event.at}-${index}`}>
            {readableRiderState(event.stage)} · {formatDateTime(event.at)}</Label>)}
        </>}
      </View>) : <Label>You have no service tickets.</Label>}
      {tickets.totalElements > 0 && <PageButtons page={current} totalPages={tickets.totalPages} onPage={next => { setExpanded(null); setPage(next); }} />}
    </RiderPanel></>;
  }}</RiderPage>;
}
