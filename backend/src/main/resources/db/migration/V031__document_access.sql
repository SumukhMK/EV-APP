-- V031: who opened a stored Aadhaar copy, and when (C29).
--
-- A masked copy is read through a five-minute signed link; each link issued
-- writes one row here, so "who looked at this rider's card" is a query.
-- Admin roles only issue links; the row records which admin.

CREATE TABLE document_access (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id   UUID NOT NULL REFERENCES tenants (id),
  rider_id    UUID NOT NULL REFERENCES riders (id),
  scan_id     UUID NOT NULL REFERENCES document_scans (id),
  actor_id    UUID REFERENCES users (id),
  accessed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_document_access_tenant_rider ON document_access (tenant_id, rider_id, accessed_at);

SELECT enable_tenant_rls('document_access');

-- The nightly sweep looks only at copies nobody confirmed; keep that cheap
-- as document_scans grows.
CREATE INDEX idx_document_scans_unconfirmed_copies ON document_scans (created_at)
  WHERE object_key IS NOT NULL AND confirmed_at IS NULL;
