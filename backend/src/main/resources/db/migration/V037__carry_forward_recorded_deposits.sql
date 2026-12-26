-- Legacy onboarding stored the plan in deposit_held_paise and the amount
-- received in deposit_paid_paise. The held field was also used for refunds
-- and repair deductions. Only copy amounts where that history is absent.
SELECT set_config('app.tenant_id', '*', true);

WITH legacy AS (
    SELECT r.id, r.tenant_id, r.deposit_held_paise AS plan, r.deposit_paid_paise AS paid
      FROM riders r
     WHERE r.deposit_plan_paise IS NULL
       AND r.deposit_paid_paise BETWEEN 0 AND r.deposit_held_paise
       AND NOT EXISTS (
           SELECT 1 FROM rider_deposit_entries e
            WHERE e.tenant_id = r.tenant_id AND e.rider_id = r.id
       )
       AND NOT EXISTS (
           SELECT 1 FROM rider_charges c
            WHERE c.tenant_id = r.tenant_id AND c.rider_id = r.id AND c.liability = 'DEPOSIT'
       )
       AND NOT EXISTS (
           SELECT 1 FROM assignments a
            WHERE a.tenant_id = r.tenant_id AND a.rider_id = r.id
              AND a.settlement_approved_on IS NOT NULL AND a.deposit_refund_paise > 0
       )
), openings AS (
    INSERT INTO rider_deposit_entries (tenant_id, rider_id, kind, source_id, amount_paise, recorded_at)
    SELECT tenant_id, id, 'OPENING', id, paid, now() FROM legacy
    RETURNING tenant_id, rider_id, amount_paise
)
UPDATE riders r
   SET deposit_plan_paise = legacy.plan, deposit_held_paise = openings.amount_paise
  FROM legacy JOIN openings ON openings.tenant_id = legacy.tenant_id AND openings.rider_id = legacy.id
 WHERE r.tenant_id = legacy.tenant_id AND r.id = legacy.id;
