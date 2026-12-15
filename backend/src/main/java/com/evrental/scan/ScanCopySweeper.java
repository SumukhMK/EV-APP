package com.evrental.scan;

import com.evrental.scan.store.DocumentStore;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Copies nobody kept (C28). A clerk scans a card with "keep a copy" ticked
 * and never saves the rider: the masked copy would otherwise stay in the
 * bucket for ever, tied to no one. Nightly, any copy whose scan is still
 * unconfirmed after 24 hours is deleted and its key cleared.
 *
 * <p>Each copy is claimed first: its key is cleared only while the scan is
 * still unconfirmed, and only a claimed copy is deleted. A clerk who saves
 * the rider while the sweep runs therefore either confirms first (the claim
 * finds nothing and the copy stays) or after (the confirmed scan simply has
 * no copy) — never a confirmed scan pointing at a deleted object. A delete
 * that then fails leaves a rare orphan in the bucket, which is the safer
 * failure. No transaction is held while the store is called. Runs under the
 * super-admin sentinel, because it is a cross-tenant job, like
 * {@code VehicleImportSweeper}.
 */
@Component
public class ScanCopySweeper {

    private static final Logger LOG = LoggerFactory.getLogger(ScanCopySweeper.class);

    /** Per run; a backlog bigger than this drains over the following nights. */
    static final int BATCH = 1000;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final DocumentStore store;

    public ScanCopySweeper(DataSource dataSource, PlatformTransactionManager txManager, DocumentStore store) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.tx = new TransactionTemplate(txManager);
        this.store = store;
    }

    private record Stale(UUID id, String key) {}

    @Scheduled(cron = "0 30 3 * * *")
    public void deleteUnconfirmedCopies() {
        if (!store.enabled()) {
            return;
        }
        List<Stale> stale = tx.execute(status -> {
            jdbc.queryForObject("SELECT set_config('app.tenant_id', '*', true)", String.class);
            return jdbc.query("""
                    SELECT id, object_key FROM document_scans
                    WHERE object_key IS NOT NULL AND confirmed_at IS NULL
                      AND created_at < now() - interval '24 hours'
                    ORDER BY created_at
                    LIMIT ?
                    """, (rs, n) -> new Stale(rs.getObject(1, UUID.class), rs.getString(2)), BATCH);
        });
        int failed = 0;
        String failure = null;
        for (Stale s : stale) {
            if (!claim(s)) {
                continue;
            }
            try {
                store.delete(s.key());
            } catch (RuntimeException e) {
                failed++;
                failure = e.getClass().getSimpleName();
            }
        }
        if (failed > 0) {
            LOG.warn("Unconfirmed copy sweep: {} of {} deletes failed ({}); those objects are orphaned",
                    failed, stale.size(), failure);
        }
    }

    /**
     * Clears the key while the scan is still unconfirmed and still points at
     * this object. The row lock serialises it with a confirm: whichever
     * commits second sees the other's change.
     *
     * @return whether this run now owns the object and should delete it
     */
    private boolean claim(Stale s) {
        Integer claimed = tx.execute(status -> {
            jdbc.queryForObject("SELECT set_config('app.tenant_id', '*', true)", String.class);
            return jdbc.update("UPDATE document_scans SET object_key = NULL "
                    + "WHERE id = ? AND object_key = ? AND confirmed_at IS NULL", s.id(), s.key());
        });
        return claimed != null && claimed == 1;
    }
}
