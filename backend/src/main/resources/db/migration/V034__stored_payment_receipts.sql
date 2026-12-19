-- A payment's printable document is a snapshot, shared by every client.
ALTER TABLE payment_collections
  ADD CONSTRAINT uq_payment_collections_tenant_id UNIQUE (tenant_id, id);

CREATE TABLE payment_receipt_documents (
  payment_id UUID PRIMARY KEY,
  tenant_id UUID NOT NULL REFERENCES tenants(id),
  filename VARCHAR(180) NOT NULL,
  pdf_bytes BYTEA NOT NULL,
  generated_at TIMESTAMPTZ NOT NULL,
  CONSTRAINT fk_receipt_document_payment FOREIGN KEY (tenant_id, payment_id)
    REFERENCES payment_collections(tenant_id, id) ON DELETE CASCADE,
  CONSTRAINT chk_receipt_document_pdf CHECK (
    octet_length(pdf_bytes) > 5 AND substring(pdf_bytes FROM 1 FOR 5) = decode('255044462d', 'hex')
  )
);

SELECT enable_tenant_rls('payment_receipt_documents');

CREATE FUNCTION reject_payment_receipt_update() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'Stored receipt PDFs cannot be changed' USING ERRCODE = '23514';
END;
$$;

CREATE TRIGGER payment_receipt_document_immutable
  BEFORE UPDATE ON payment_receipt_documents
  FOR EACH ROW EXECUTE FUNCTION reject_payment_receipt_update();
