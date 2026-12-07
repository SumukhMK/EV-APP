package com.evrental.scan;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the {@code document_scans} row for one scan, in its own short
 * transaction under the scanning user's tenant.
 *
 * <p>Only the names of the fields found are stored, never their values: the
 * log answers "how often does a scan fill the form", and a list of names and
 * addresses would make it a second copy of the rider register without the
 * register's encryption.
 */
@Repository
public class ScanLog {

    private final JdbcTemplate jdbc;

    public ScanLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param aadhaarLast4 stored only when it is exactly four digits
     * @return the new row's id, which the client sends back on confirm
     */
    @Transactional
    public UUID record(UUID tenantId, UUID userId, ScanResult r, String aadhaarLast4, long durationMs) {
        // A file scan runs outside TenantFilter so it holds no connection while
        // parsing; nothing has told Postgres the tenant, and RLS would refuse
        // the insert. Under the filter (/parse) this joins its transaction and
        // sets the same value again.
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
        String[] fields = r.fields().keySet().toArray(String[]::new);
        String last4 = aadhaarLast4 != null && aadhaarLast4.matches("\\d{4}") ? aadhaarLast4 : null;
        int duration = (int) Math.min(Integer.MAX_VALUE, Math.max(0, durationMs));
        return jdbc.queryForObject(
                "INSERT INTO document_scans (tenant_id, kind, source, signature, fields_found, "
                        + "aadhaar_last4, duration_ms, created_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id",
                UUID.class,
                tenantId, r.kind().name(), r.source().name(),
                r.signature() == null ? null : r.signature().name(),
                fields, last4, duration, userId);
    }
}
