package com.evrental.payment;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Immutable PDFs in the payment transaction, available to every server copy. */
@Repository
public class ReceiptDocuments {
    private final JdbcTemplate jdbc;

    public ReceiptDocuments(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ReceiptPdf getOrCreate(UUID tenantId, CollectionResponses.Payment payment, Instant generatedAt) {
        // Also serializes the first request for payments made before V034.
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext(?))", "receipt:" + payment.id());
        var stored = jdbc.query("SELECT filename, pdf_bytes FROM payment_receipt_documents WHERE payment_id = ?",
                (rs, index) -> new ReceiptPdf(rs.getString(1), rs.getBytes(2)), payment.id());
        if (!stored.isEmpty()) return stored.getFirst();

        ReceiptPdf pdf = ReceiptPdf.render(payment);
        jdbc.update("""
                INSERT INTO payment_receipt_documents (payment_id, tenant_id, filename, pdf_bytes, generated_at)
                VALUES (?, ?, ?, ?, ?)
                """, payment.id(), tenantId, pdf.filename(), pdf.bytes(), Timestamp.from(generatedAt));
        return pdf;
    }
}
