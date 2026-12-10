-- V030: one row per document scan.
--
-- A record that a scan happened and what it found, never what the card says:
-- field names only, plus the last four Aadhaar digits the confirm step checks
-- the typed number against. The name, address and full number stay with the
-- rider record, which encrypts the number at rest.
--
-- The confirm columns (rider_id .. confirmed_at) are filled when staff save
-- the form, so "how often was the scan right first time" is a query here.
-- object_key is for the masked copy a later phase may store.

CREATE TABLE document_scans (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tenant_id     UUID NOT NULL REFERENCES tenants (id),
  kind          VARCHAR(16) NOT NULL,
  source        VARCHAR(16) NOT NULL,
  signature     VARCHAR(16),
  fields_found  TEXT[] NOT NULL,
  aadhaar_last4 CHAR(4),
  duration_ms   INTEGER NOT NULL,
  created_by    UUID REFERENCES users (id),
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  rider_id      UUID REFERENCES riders (id),
  vehicle_id    UUID REFERENCES vehicles (id),
  edited_fields TEXT[],
  confirmed_at  TIMESTAMPTZ,
  object_key    TEXT,

  CONSTRAINT chk_scan_kind CHECK (kind IN ('AADHAAR','CHASSIS')),
  CONSTRAINT chk_scan_source CHECK (source IN
    ('SECURE_QR','OLD_QR','PDF_TEXT','OCR','DEVICE_QR','DEVICE_OCR','NONE')),
  CONSTRAINT chk_scan_signature CHECK (signature IN ('VERIFIED','NOT_VERIFIED','NOT_SIGNED')),
  CONSTRAINT chk_scan_last4 CHECK (aadhaar_last4 ~ '^[0-9]{4}$'),
  CONSTRAINT chk_scan_duration CHECK (duration_ms >= 0)
);

CREATE INDEX idx_document_scans_tenant_created ON document_scans (tenant_id, created_at);

SELECT enable_tenant_rls('document_scans');
