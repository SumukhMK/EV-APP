-- V035: a record of every admin reset of a rider's app login.
--
-- A reset hands the rider's account to whoever learns the new password, so it
-- belongs on the audit trail beside role and plan changes. The row is written
-- by the code that performs the reset, in the same transaction, so a line
-- means the reset happened. Neither password is stored, only whether the
-- sign-in email changed.

CREATE TABLE rider_login_resets (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id     UUID NOT NULL REFERENCES tenants (id),
  rider_id      UUID NOT NULL REFERENCES riders (id),
  from_email    VARCHAR(160) NOT NULL,
  to_email      VARCHAR(160) NOT NULL,
  actor_name    VARCHAR(100) NOT NULL,
  occurred_on   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_rider_login_resets ON rider_login_resets (tenant_id, occurred_on DESC);
SELECT enable_tenant_rls('rider_login_resets');
