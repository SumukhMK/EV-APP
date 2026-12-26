ALTER TABLE riders
  ADD COLUMN deposit_plan_paise BIGINT CHECK (deposit_plan_paise >= 0),
  ADD CONSTRAINT uq_riders_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE rider_deposit_entries (
  tenant_id UUID NOT NULL,
  rider_id UUID NOT NULL,
  kind TEXT NOT NULL CHECK (kind IN ('OPENING', 'TOP_UP', 'DEDUCTION', 'REFUND')),
  source_id UUID NOT NULL,
  amount_paise BIGINT NOT NULL,
  recorded_by UUID,
  recorded_at TIMESTAMPTZ NOT NULL,
  PRIMARY KEY (tenant_id, rider_id, kind, source_id),
  FOREIGN KEY (tenant_id, rider_id) REFERENCES riders (tenant_id, id) ON DELETE CASCADE,
  CHECK ((kind = 'OPENING' AND amount_paise >= 0)
      OR (kind = 'TOP_UP' AND amount_paise > 0)
      OR (kind IN ('DEDUCTION', 'REFUND') AND amount_paise < 0))
);

CREATE INDEX idx_rider_deposit_entries_rider ON rider_deposit_entries (rider_id);

CREATE UNIQUE INDEX uq_rider_deposit_opening
  ON rider_deposit_entries (tenant_id, rider_id) WHERE kind = 'OPENING';

SELECT enable_tenant_rls('rider_deposit_entries');

CREATE FUNCTION reject_rider_deposit_entry_change() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP = 'DELETE' AND pg_trigger_depth() > 1 THEN
    RETURN OLD;
  END IF;
  RAISE EXCEPTION 'Deposit entries cannot be changed' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER rider_deposit_entries_immutable
  BEFORE UPDATE OR DELETE ON rider_deposit_entries
  FOR EACH ROW EXECUTE FUNCTION reject_rider_deposit_entry_change();
