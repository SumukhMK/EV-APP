-- Every closed repair says who paid for it: the rider, the deposit, or the company.
--
-- Before this, "deduct from the security deposit" raised a charge that sat
-- OPEN until a settlement that might never come — the deposit shown everywhere
-- stayed whole — and "company pays" left no record at all.
--
-- From here (RiderChargeService.raiseFor):
--   DEPOSIT  taken out of riders.deposit_held_paise when the job closes and
--            settled at once; what the deposit cannot cover is a RIDER charge.
--   COMPANY  a row settled at once — never billed, never owed, but visible.
--
-- This applies the same to what is already there.

SELECT set_config('app.tenant_id', '*', true);

ALTER TABLE rider_charges DROP CONSTRAINT IF EXISTS chk_rc_liability;
ALTER TABLE rider_charges ADD CONSTRAINT chk_rc_liability
  CHECK (liability IN ('RIDER', 'DEPOSIT', 'COMPANY'));

-- 1. Open deposit deductions: take them out of the deposit now.
DO $$
DECLARE
  c record;
  held bigint;
  covered bigint;
BEGIN
  FOR c IN
    SELECT id, tenant_id, rider_id, vehicle_id, amount_paise, period_start
      FROM rider_charges
     WHERE liability = 'DEPOSIT' AND status = 'OPEN'
     ORDER BY charged_on
  LOOP
    SELECT GREATEST(deposit_held_paise, 0) INTO held FROM riders WHERE id = c.rider_id FOR UPDATE;
    covered := LEAST(c.amount_paise, COALESCE(held, 0));

    IF covered = 0 THEN
      -- Nothing held: the rider owes it like any other repair.
      UPDATE rider_charges SET liability = 'RIDER' WHERE id = c.id;
    ELSE
      UPDATE riders SET deposit_held_paise = deposit_held_paise - covered WHERE id = c.rider_id;
      UPDATE rider_charges SET amount_paise = covered, status = 'SETTLED', settled_on = now() WHERE id = c.id;
      IF c.amount_paise > covered THEN
        INSERT INTO rider_charges (tenant_id, rider_id, vehicle_id, amount_paise, liability, status, period_start)
        VALUES (c.tenant_id, c.rider_id, c.vehicle_id, c.amount_paise - covered, 'RIDER', 'OPEN', c.period_start);
      END IF;
    END IF;
  END LOOP;
END $$;

-- 2. Company-paid repairs closed before this: a settled record each, so the
--    cost shows. A walk-in's parts paid at the counter were the rider's.
INSERT INTO rider_charges (tenant_id, rider_id, service_job_id, vehicle_id, amount_paise, liability,
                           status, charged_on, settled_on, period_start)
SELECT sj.tenant_id, sj.rider_id, sj.id, sj.vehicle_id,
       sj.total_cost_paise - CASE WHEN sj.category = 'WALK_IN_RSA' THEN sj.parts_paid_paise ELSE 0 END,
       'COMPANY', 'SETTLED', sj.closed_on, sj.closed_on,
       (sj.closed_on AT TIME ZONE 'Asia/Kolkata')::date
  FROM service_jobs sj
 WHERE sj.status = 'CLOSED'
   AND sj.liability = 'COMPANY'
   AND sj.rider_id IS NOT NULL
   AND sj.closed_on IS NOT NULL
   AND sj.total_cost_paise - CASE WHEN sj.category = 'WALK_IN_RSA' THEN sj.parts_paid_paise ELSE 0 END > 0
   AND NOT EXISTS (SELECT 1 FROM rider_charges rc WHERE rc.service_job_id = sj.id);
