package com.evrental.scan;

import java.util.List;
import java.util.Optional;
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

    /** What confirm needs to know about a scan; empty when it is not this tenant's (RLS). */
    public Optional<ScanRow> find(UUID id) {
        return jdbc.query("SELECT kind, aadhaar_last4, confirmed_at IS NOT NULL AS confirmed "
                        + "FROM document_scans WHERE id = ?",
                (rs, n) -> new ScanRow(ScanKind.valueOf(rs.getString("kind")),
                        rs.getString("aadhaar_last4"), rs.getBoolean("confirmed")), id)
                .stream().findFirst();
    }

    /**
     * The vehicle with this registry id, as its internal id; empty when not this tenant's (RLS).
     * Case-insensitive, like VehicleRepository, so the lower(registry_id) unique index serves it.
     */
    public Optional<UUID> vehicleIdByCode(String registryId) {
        return jdbc.queryForList("SELECT id FROM vehicles WHERE lower(registry_id) = lower(?)",
                        UUID.class, registryId)
                .stream().findFirst();
    }

    /** The rider with this code (any case) and their stored (encrypted) Aadhaar; empty when not this tenant's. */
    public Optional<RiderRef> riderByCode(String riderCode) {
        return jdbc.query("SELECT id, aadhaar_encrypted FROM riders WHERE lower(rider_code) = lower(?)",
                        (rs, n) -> new RiderRef(rs.getObject("id", UUID.class), rs.getString("aadhaar_encrypted")),
                        riderCode)
                .stream().findFirst();
    }

    /**
     * @return false when another request confirmed the scan first; the
     *     {@code confirmed_at IS NULL} guard makes the first one win
     */
    public boolean confirm(UUID id, UUID riderId, UUID vehicleId, List<String> editedFields) {
        String[] edited = editedFields == null ? new String[0] : editedFields.toArray(String[]::new);
        return jdbc.update("UPDATE document_scans SET rider_id = ?, vehicle_id = ?, edited_fields = ?, "
                        + "confirmed_at = now() WHERE id = ? AND confirmed_at IS NULL",
                riderId, vehicleId, edited, id) == 1;
    }

    /**
     * Records where a scan's masked copy was stored. Like {@link #record}, it
     * runs after a file scan that held no transaction, so it names the tenant
     * itself.
     *
     * @return whether exactly the one scan row took the key; false when the
     *     row is gone or not this tenant's, and then nothing points at the copy
     */
    @Transactional
    public boolean setObjectKey(UUID tenantId, UUID scanId, String objectKey) {
        jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, tenantId.toString());
        return jdbc.update("UPDATE document_scans SET object_key = ? WHERE id = ?", objectKey, scanId) == 1;
    }

    /**
     * The newest confirmed Aadhaar scan of this rider (code, any case) that
     * kept a copy; empty when there is none, or the rider is not this
     * tenant's (RLS).
     */
    public Optional<StoredCopy> copyForRider(String riderCode) {
        return jdbc.query("SELECT s.tenant_id, s.rider_id, s.id, s.object_key "
                        + "FROM document_scans s JOIN riders r ON r.id = s.rider_id "
                        + "WHERE lower(r.rider_code) = lower(?) AND s.kind = 'AADHAAR' "
                        + "AND s.confirmed_at IS NOT NULL AND s.object_key IS NOT NULL "
                        + "ORDER BY s.confirmed_at DESC LIMIT 1",
                        (rs, n) -> new StoredCopy(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                                rs.getObject(3, UUID.class), rs.getString(4)),
                        riderCode)
                .stream().findFirst();
    }

    /** One row per signed link issued (C29). */
    public void recordAccess(StoredCopy copy, UUID actorId) {
        jdbc.update("INSERT INTO document_access (tenant_id, rider_id, scan_id, actor_id) VALUES (?, ?, ?, ?)",
                copy.tenantId(), copy.riderId(), copy.scanId(), actorId);
    }

    /** The last 4 digits stay out of {@code toString()}, like every other document value (C25). */
    public record ScanRow(ScanKind kind, String aadhaarLast4, boolean confirmed) {
        @Override
        public String toString() {
            return "ScanRow[kind=" + kind + ", confirmed=" + confirmed + "]";
        }
    }

    public record StoredCopy(UUID tenantId, UUID riderId, UUID scanId, String objectKey) {}

    public record RiderRef(UUID id, String aadhaarEncrypted) {
        @Override
        public String toString() {
            return "RiderRef[id=" + id + "]";
        }
    }
}
