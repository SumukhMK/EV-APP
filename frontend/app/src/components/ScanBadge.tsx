import type { ScanField } from '../types/scan';
import type { StatusTone } from '../theme/tokens';
import { StateChip } from './StateChip';

/**
 * How far to trust a value a scan filled in. Only a signed QR earns
 * "Verified"; anything read less certainly asks the operator to look.
 */
function scanBadgeLabel(field: ScanField): { label: string; tone: StatusTone } {
  if (field.confidence === 'HIGH' && field.source === 'SECURE_QR') return { label: 'Verified', tone: 'good' };
  if (field.confidence === 'MEDIUM' || field.confidence === 'LOW') return { label: 'Check this', tone: 'caution' };
  return { label: 'From scan', tone: 'neutral' };
}

export function ScanBadge({ field }: { field: ScanField }) {
  const { label, tone } = scanBadgeLabel(field);
  return <StateChip label={label} tone={tone} />;
}
