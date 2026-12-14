import { useFormContext, useWatch } from 'react-hook-form';
import { Panel } from '../../../components/Panel';
import { Mono } from '../../../components/Mono';
import { DefinitionList } from '../../../components/DefinitionList';
import { InfoTip } from '../../../components/InfoTip';
import { rupeesWithSymbol } from '../../../lib/format';
import { BILLING_DAY_LABEL, PAYMENT_METHOD_LABEL } from '../../../lib/labels';
import type { OnboardRiderValues } from '../../../lib/schemas/rider';

/** Subscribe where the preview is rendered so typing does not rebuild every form section. */
export function RiderOnboardingSummary({ aadhaarVerified }: { aadhaarVerified: boolean }) {
  const { control } = useFormContext<OnboardRiderValues>();
  const [name, phone, planRupees, billingDay, depositRupees, paymentMode, workingPlatform] = useWatch({
    control, name: ['name', 'phone', 'planRupees', 'billingDay', 'depositRupees', 'paymentMode', 'workingPlatform'],
  });
  const preview = { name, phone, planRupees, billingDay, depositRupees, paymentMode, workingPlatform };
  return (
    <Panel
      label={<>Summary <InfoTip title="The rider id is generated on deployment. A rider joins the register with no bike and KYC pending — a bike is assigned from their record afterwards, and a pending KYC does not block the assignment." /></>}
    >
      <DefinitionList
        columns={2}
        items={[
          { label: 'Name', value: preview.name || '—' },
          {
            label: 'Aadhaar',
            value: (
              <Mono sx={{ fontSize: 13 }}>
                {aadhaarVerified
                  ? 'Verified'
                  : 'Not verified'}
              </Mono>
            ),
          },
          { label: 'Phone', value: <Mono sx={{ fontSize: 13 }}>{preview.phone || '—'}</Mono> },
          {
            label: 'Weekly rent',
            value: (
              <Mono sx={{ fontSize: 13 }}>
                {preview.planRupees ? rupeesWithSymbol(preview.planRupees * 100) : '—'}
              </Mono>
            ),
          },
          {
            label: 'Rent cycle',
            value: preview.billingDay ? `${BILLING_DAY_LABEL[preview.billingDay]} cycle` : '—',
          },
          {
            label: 'Deposit',
            value: (
              <Mono sx={{ fontSize: 13 }}>
                {rupeesWithSymbol((preview.depositRupees ?? 0) * 100)}
              </Mono>
            ),
          },
          {
            label: 'Mode of payment',
            value: preview.paymentMode ? PAYMENT_METHOD_LABEL[preview.paymentMode] : '—',
          },
          {
            label: 'Platform',
            value: preview.workingPlatform || '—',
          },
          {
            label: 'KYC',
            // Nothing is verified at onboarding; KYC is decided later on the rider record.
            value: 'Pending',
          },
          { label: 'Bike', value: 'Assigned separately' },
        ]}
      />
    </Panel>
  );
}
