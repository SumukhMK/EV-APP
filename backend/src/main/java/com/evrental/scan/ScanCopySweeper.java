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
 * <p>The object goes first, then the key, and no transaction is held while
 * the store is called: a delete that fails leaves the key for the next run,
 * so nothing is orphaned in the bucket. Runs under the super-admin sentinel,
 * because it is a cross-tenant job, like {@code VehicleImportSweeper}.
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
        for (Stale s : stale) {
            try {
                store.delete(s.key());
            } catch (RuntimeException e) {
                failed++;
                continue;
            }
            tx.executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT set_config('app.tenant_id', '*', true)", String.class);
                jdbc.update("UPDATE document_scans SET object_key = NULL WHERE id = ? AND object_key = ?",
                        s.id(), s.key());
            });
        }
        if (failed > 0) {
            LOG.warn("Unconfirmed copy sweep: {} of {} deletes failed; retried next run", failed, stale.size());
        }
    }
}
