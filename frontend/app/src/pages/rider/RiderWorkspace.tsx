import { useState } from 'react';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import ButtonBase from '@mui/material/ButtonBase';
import BuildOutlined from '@mui/icons-material/BuildOutlined';
import SosOutlined from '@mui/icons-material/SosOutlined';
import TwoWheelerOutlined from '@mui/icons-material/TwoWheelerOutlined';
import PaymentsOutlined from '@mui/icons-material/PaymentsOutlined';
import PersonOutlined from '@mui/icons-material/PersonOutlined';
import ArrowForward from '@mui/icons-material/ArrowForward';
import ChevronRight from '@mui/icons-material/ChevronRight';
import type { ReactNode } from 'react';
import { base, mix, neutral, radius, status, type StatusTone } from '../../theme/tokens';
import { hoverLift } from '../../theme/motion';
import MenuItem from '@mui/material/MenuItem';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogTitle from '@mui/material/DialogTitle';
import Stack from '@mui/material/Stack';
import TextField from '@mui/material/TextField';
import Typography from '@mui/material/Typography';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { PageHeader } from '../../components/PageHeader';
import { DefinitionList } from '../../components/DefinitionList';
import { Panel } from '../../components/Panel';
import { StateChip } from '../../components/StateChip';
import { Mono } from '../../components/Mono';
import { SimpleTable } from '../../components/SimpleTable';
import useMediaQuery from '@mui/material/useMediaQuery';
import type { Theme } from '@mui/material/styles';
import { RouteFallback } from '../../components/RouteFallback';
import { ReceiptDownload } from './ReceiptDownload';
import { getWorkspace, submitTicket, type RiderWorkspaceData, type TicketRequest } from '../../lib/api/riderWorkspace';
import { formatDate, formatDateTime, rupeesWithSymbol as money } from '../../lib/format';
import { useToast } from '../../app/toastContext';
import { useSession } from '../../app/sessionContext';
import { readableRiderState as readable } from '../../../../../packages/shared/src/riderPresentation';

const titles: Record<string, string> = {
  home: 'Home', vehicle: 'My Vehicle', service: 'Service', payments: 'Payments', profile: 'Profile',
};
const grid = { display: 'grid', gridTemplateColumns: { xs: '1fr', md: 'repeat(2, minmax(0, 1fr))' }, gap: 4 };

function VehiclePreview() {
  return <Panel label="My vehicle · sample" action={<StateChip label="Active" tone="good" />}>
    <Typography variant="h4">EY-1025</Typography>
    <Typography color="text.secondary" sx={{ mb: 4 }}>OLA S1X · KA51EV1025</Typography>
    <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 3 }}>
      <Box><Typography variant="overline">Battery</Typography><Typography variant="h5">78%</Typography></Box>
      <Box><Typography variant="overline">Odometer</Typography><Typography variant="h5">18,420 km</Typography></Box>
    </Box>
  </Panel>;
}

function QuickAction({ title, description, icon, tone = 'neutral', to, onClick, disabled, badge }: {
  title: string; description: string; icon: ReactNode; tone?: StatusTone;
  to?: string; onClick?: () => void; disabled?: boolean; badge?: string;
}) {
  const prominent = tone !== 'neutral';
  return <ButtonBase {...(to ? { component: Link, to } : { onClick, disabled })}
    sx={[hoverLift, {
      width: '100%', minWidth: 0, minHeight: prominent ? 76 : 68, p: prominent ? 4 : 3.5, gap: 4, textAlign: 'left',
      justifyContent: 'flex-start', border: '1px solid',
      borderColor: prominent ? mix(status[tone].fg, 24) : base.divider,
      borderRadius: `${radius.lg}px`, bgcolor: prominent ? base.surface : mix(base.raised, 50), color: base.text,
      '&:hover': { bgcolor: base.raised },
      '&.Mui-focusVisible': { outline: `2px solid ${base.accent}`, outlineOffset: 2 },
      '&.Mui-disabled': { opacity: 0.5 },
    }]}>
    <Box sx={{ display: 'grid', placeItems: 'center', flexShrink: 0, width: 42, height: 42,
      borderRadius: `${radius.md}px`, bgcolor: prominent ? mix(status[tone].fg, 12) : base.raised,
      color: prominent ? status[tone].fg : base.text,
      border: '1px solid', borderColor: prominent ? mix(status[tone].fg, 24) : 'transparent' }}>{icon}</Box>
    <Box sx={{ flex: 1, minWidth: 0 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', flexWrap: 'wrap', gap: 1 }}>
        <Typography variant="body2" sx={{ fontWeight: 600 }}>{title}</Typography>
        {badge && <Typography variant="caption" sx={{ color: status.caution.fg, bgcolor: status.caution.bg,
          border: '1px solid', borderColor: mix(status.caution.fg, 30), borderRadius: `${radius.lg}px`, px: 1, lineHeight: 1.4 }}>{badge}</Typography>}
      </Box>
      <Typography variant="caption" component="span" sx={{ display: 'block', color: neutral[400], mt: 0.25 }}>{description}</Typography>
    </Box>
    {prominent ? <ArrowForward fontSize="small" sx={{ color: neutral[500] }} /> : <ChevronRight fontSize="small" sx={{ color: neutral[500] }} />}
  </ButtonBase>;
}

function QuickActions({ canRequest, open }: { canRequest: boolean; open: (type: TicketRequest['type']) => void }) {
  return <Panel label="Quick actions" sx={{ '& > div:first-of-type .MuiTypography-overline': {
    typography: 'h5', color: base.text, textTransform: 'none', letterSpacing: 'normal',
  } }}>
    <Typography variant="body2" sx={{ color: neutral[400], mt: -2, mb: 3 }}>Get support, manage your vehicle, or update account details</Typography>
    <Stack spacing={2}>
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', md: 'repeat(2, minmax(0, 1fr))' } }}>
        <QuickAction title="Raise service ticket" description="Schedule maintenance or report an issue" icon={<BuildOutlined fontSize="small" />} tone="accent" disabled={!canRequest} onClick={() => open('SERVICE')} />
        <QuickAction title="Roadside assistance" description="Immediate towing, battery, or tire help" icon={<SosOutlined />} tone="caution" badge="24/7" disabled={!canRequest} onClick={() => open('RSA')} />
      </Box>
      {!canRequest && <Typography variant="body2" color="text.secondary">Requests are available when a vehicle is assigned.</Typography>}
      <Box sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, minmax(0, 1fr))' } }}>
        <QuickAction title="My Vehicle" description="Health, specs & docs" icon={<TwoWheelerOutlined fontSize="small" />} to="/rider/vehicle" />
        <QuickAction title="Payments" description="Invoices & billing" icon={<PaymentsOutlined fontSize="small" />} to="/rider/payments" />
        <QuickAction title="Profile" description="Driver & preferences" icon={<PersonOutlined fontSize="small" />} to="/rider/profile" />
      </Box>
    </Stack>
  </Panel>;
}

function RentSummary({ data }: { data: RiderWorkspaceData }) {
  // Same order as the rider app: what is owed now first, then the weekly plan.
  return <Panel label="Rider dues" action={data.balance <= 0 && <StateChip label="Paid" tone="good" />}>
    <Typography variant="caption" color="text.secondary">{data.balance < 0 ? 'Credit' : 'Current due'}</Typography>
    <Typography variant="h4">{money(Math.abs(data.balance))}</Typography>
    <DefinitionList items={[
      { label: 'Weekly dues', value: money(data.rider.planAmount) },
      { label: 'Next billing date', value: data.nextDue ? formatDate(data.nextDue) : 'No scheduled date' },
    ]} />
  </Panel>;
}

function Vehicle({ data }: { data: RiderWorkspaceData }) {
  return <>
    <Box sx={grid}>
      <VehiclePreview />
      <Panel label="Assigned vehicle">
        {data.vehicle ? <DefinitionList items={[
          { label: 'Vehicle ID', value: data.rider.currentVehicleId }, { label: 'Model', value: data.vehicle.model },
          { label: 'Registration', value: data.vehicle.registration || 'Not recorded' },
          { label: 'Hub', value: data.vehicle.hub }, { label: 'Battery type', value: data.vehicle.battery },
        ]} /> : 'You have no vehicle assigned.'}
      </Panel>
    </Box>
    <Panel label="Vehicle documents">No vehicle documents are available to view.</Panel>
  </>;
}

function Profile({ data }: { data: RiderWorkspaceData }) {
  const { rider } = data;
  return <Box sx={grid}>
    <Panel label="Personal information" action={<StateChip label={readable(rider.status)} />}>
      <Typography variant="h5">{rider.name}</Typography>
      <DefinitionList items={[
        { label: 'Rider ID', value: rider.id }, { label: 'Phone', value: rider.phone },
        { label: 'Address', value: rider.localAddress || 'Not recorded' },
        { label: 'Alternate contact', value: rider.alternateNumber1 || 'Not recorded' },
      ]} />
    </Panel>
    <Panel label="KYC and documents">
      <DefinitionList items={[
        { label: 'Verification', value: readable(rider.kycStatus) },
        { label: 'Rental agreement', value: 'No file available' },
        { label: 'Handover / PDI', value: 'No file available' },
        { label: 'Deposit held', value: money(rider.depositHeld) },
      ]} />
    </Panel>
    <Panel label="Rental history">
      <DefinitionList items={[{ label: 'Onboarded', value: formatDate(rider.onboardedOn) }]} />
      {rider.assignments.length ? rider.assignments.map((item, index) => (
        <DefinitionList key={`${item.vehicleId}-${item.startedOn}-${index}`} items={[{
          label: item.vehicleId,
          value: `${formatDate(item.startedOn)} – ${item.endedOn ? formatDate(item.endedOn) : 'Present'} (${item.days} ${item.days === 1 ? 'day' : 'days'})`,
        }]} />
      )) : <Typography color="text.secondary">No vehicle handovers recorded.</Typography>}
    </Panel>
    <Panel label="Help and support">
      <Stack spacing={2}>
        <Button component={Link} to="/rider/service" variant="outlined" fullWidth>Service and roadside assistance</Button>
        <Button component={Link} to="/rider/payments" variant="outlined" fullWidth>Payment history</Button>
      </Stack>
    </Panel>
  </Box>;
}

function Payments({ data }: { data: RiderWorkspaceData }) {
  const compact = useMediaQuery((theme: Theme) => theme.breakpoints.down('sm'));
  const amount = (p: RiderWorkspaceData['payments'][number]) => (
    <Mono sx={{ color: p.kind === 'REVERSAL' || p.reversed ? undefined : 'success.main' }}>{money(p.amount)}</Mono>
  );
  return <><RentSummary data={data} /><Panel label="Payment history">
    {!data.payments.length ? 'No payments recorded.' : compact ? (
      <Stack>
        {data.payments.map((p, i) => (
          <Stack key={`${p.receipt ?? p.date}-${i}`} spacing={2}
            sx={{ py: 3, borderBottom: `1px solid ${neutral[900]}`, '&:last-of-type': { border: 0 } }}>
            <Stack direction="row" spacing={3} sx={{ justifyContent: 'space-between', alignItems: 'baseline' }}>
              <Typography variant="body2" color="text.secondary">{formatDate(p.date)}</Typography>
              {amount(p)}
            </Stack>
            <ReceiptDownload payment={p} compact />
          </Stack>
        ))}
      </Stack>
    ) : (
      <SimpleTable
        rows={data.payments}
        getRowKey={(payment, index) => `${payment.receipt ?? payment.date}-${index}`}
        scrollable
        columns={[
          { key: 'when', header: 'When', width: 120, render: (p) => <Mono>{formatDate(p.date)}</Mono> },
          { key: 'receipt', header: 'Receipt', width: 180, render: (p) => <ReceiptDownload payment={p} /> },
          { key: 'amount', header: 'Amount', align: 'right', width: 130, render: amount },
        ]}
      />
    )}
  </Panel></>;
}

function Tickets({ data }: { data: RiderWorkspaceData }) {
  return <Panel label="Service tickets">{data.tickets.length ? <Stack spacing={3}>
    {data.tickets.map((ticket) => <Panel key={ticket.id} label={ticket.id}
      subtitle={ticket.issue || 'Vehicle service'} collapsible defaultOpen={false}
      action={<StateChip label={readable(ticket.status)} tone={ticket.closed ? 'good' : 'accent'} />}>
      <DefinitionList items={[
        { label: 'Vehicle', value: ticket.vehicle }, { label: 'Raised', value: formatDateTime(ticket.opened) },
        ...(ticket.closed ? [{ label: 'Closed', value: formatDateTime(ticket.closed) }] : []),
      ]} />
      <Box component="ol" aria-label="Service timeline" sx={{ pl: 4 }}>
        {data.events.filter((event) => event.ticket === ticket.id).map((event, index) => (
          <li key={index}>{readable(event.stage)} · {formatDateTime(event.at)}</li>
        ))}
      </Box>
    </Panel>)}
  </Stack> : 'You have no service tickets.'}</Panel>;
}

function RequestDialog({ type, vehicle, onClose, onSaved }: {
  type: TicketRequest['type']; vehicle: string; onClose: () => void; onSaved: () => Promise<void>;
}) {
  const [issue, setIssue] = useState('');
  const [damage, setDamage] = useState<TicketRequest['damage']>('NONE');
  const [location, setLocation] = useState('');
  const save = useMutation({ mutationFn: submitTicket, onSuccess: onSaved });
  const roadside = type === 'RSA';
  return <Dialog open onClose={save.isPending ? undefined : onClose} fullWidth maxWidth="sm" aria-labelledby="request-title">
    <Box component="form" onSubmit={(event) => {
      event.preventDefault();
      if (!save.isPending && issue.trim() && (!roadside || location.trim()))
        save.mutate({ type, damage, issue: issue.trim(), location: location.trim() });
    }}>
      <DialogTitle id="request-title">{roadside ? 'Request roadside assistance' : 'Raise service ticket'}</DialogTitle>
      <DialogContent><Stack spacing={3} sx={{ pt: 1 }}>
        <Typography>Assigned vehicle · {vehicle}</Typography>
        <TextField label="Describe the issue" required multiline minRows={2} value={issue}
          slotProps={{ htmlInput: { maxLength: 2000 } }} onChange={(event) => setIssue(event.target.value)} />
        <TextField select label="Visible damage" value={damage} onChange={(event) => setDamage(event.target.value as TicketRequest['damage'])}>
          <MenuItem value="NONE">No visible damage</MenuItem><MenuItem value="MINOR">Minor damage</MenuItem>
          <MenuItem value="MAJOR">Major damage</MenuItem><MenuItem value="ACCIDENT">Accident</MenuItem>
        </TextField>
        <TextField label="Location" required={roadside} value={location} slotProps={{ htmlInput: { maxLength: 100 } }}
          onChange={(event) => setLocation(event.target.value)} />
        {save.error && <Alert severity="error">{save.error.message}</Alert>}
      </Stack></DialogContent>
      <DialogActions><Button variant="text" disabled={save.isPending} onClick={onClose}>Cancel</Button>
        <Button type="submit" disabled={save.isPending || !issue.trim() || (roadside && !location.trim())}>Submit request</Button>
      </DialogActions>
    </Box>
  </Dialog>;
}

export default function RiderWorkspace({ section }: { section: string }) {
  const { user } = useSession();
  const client = useQueryClient();
  const queryKey = ['rider-workspace', user.email];
  const query = useQuery({ queryKey, queryFn: getWorkspace });
  const [request, setRequest] = useState<TicketRequest['type'] | null>(null);
  const notify = useToast();
  const data = query.data;
  const open = (type: TicketRequest['type']) => setRequest(type);
  const actions = <>
    <Button disabled={!data?.rider.currentVehicleId} onClick={() => open('SERVICE')}>Raise service ticket</Button>
    <Button variant="outlined" disabled={!data?.rider.currentVehicleId} onClick={() => open('RSA')}>Roadside assistance</Button>
  </>;
  return <>
    <PageHeader section="My rental" title={section === 'home' ? 'Welcome, ' + user.name.split(' ')[0] : titles[section]} />
    <Stack spacing={4} sx={{ mt: 4 }}>
      {query.isPending && <RouteFallback />}
      {query.isError && <Alert severity="error" action={<Button onClick={() => query.refetch()}>Retry</Button>}>{query.error.message}</Alert>}
      {data && <>
        {section === 'home' && <>
          <Box sx={grid}><VehiclePreview /><RentSummary data={data} /></Box>
          <QuickActions canRequest={Boolean(data.rider.currentVehicleId)} open={open} />
          <Panel label="Latest service" action={<Button component={Link} to="/rider/service" variant="text">View tickets</Button>}>
            {data.tickets[0] ? <Typography>{data.tickets[0].id} · {data.tickets[0].issue || 'Vehicle service'} · {readable(data.tickets[0].status)}</Typography> : 'You have no service tickets.'}
          </Panel>
        </>}
        {section === 'vehicle' && <Vehicle data={data} />}
        {section === 'service' && <><Stack direction="row" sx={{ gap: 2, flexWrap: 'wrap' }}>{actions}</Stack>{!data.rider.currentVehicleId && <Typography>Requests are available when a vehicle is assigned.</Typography>}<Tickets data={data} /></>}
        {section === 'payments' && <Payments data={data} />}
        {section === 'profile' && <Profile data={data} />}
        {request && data.rider.currentVehicleId && <RequestDialog type={request} vehicle={data.rider.currentVehicleId}
          onClose={() => setRequest(null)} onSaved={async () => {
            setRequest(null);
            notify('Your service ticket was created.');
            await client.invalidateQueries({ queryKey });
          }} />}
      </>}
    </Stack>
  </>;
}
