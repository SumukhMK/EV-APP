package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.ScanCopySweeper;
import com.evrental.scan.store.DocumentStore;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

/** The nightly sweep of copies whose scan nobody confirmed (C28). */
class ScanCopySweeperTest extends ScanStorageTestBase {

    @Autowired
    private ScanCopySweeper sweeper;

    @Autowired
    private PlatformTransactionManager txManager;

    /** A store whose delete runs {@code onDelete} instead of touching the bucket. */
    private static DocumentStore store(Consumer<String> onDelete) {
        return new DocumentStore() {
            @Override
            public boolean enabled() {
                return true;
            }

            @Override
            public void put(String key, byte[] jpeg) {
                throw new UnsupportedOperationException();
            }

            @Override
            public URL presignedGet(String key, Duration ttl) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void delete(String key) {
                onDelete.accept(key);
            }
        };
    }

    /** A scan with a stored copy, {@code hoursAgo} old; returns its id. */
    private UUID scanWithCopy(int hoursAgo, boolean confirmed) {
        UUID id = UUID.randomUUID();
        String key = TENANT + "/scans/" + id + ".jpg";
        superAdmin(jdbc -> jdbc.update("INSERT INTO document_scans (id, tenant_id, kind, source, fields_found, "
                        + "duration_ms, created_at, confirmed_at, object_key) "
                        + "VALUES (?, ?, 'AADHAAR', 'OCR', ARRAY['name'], 5, now() - make_interval(hours => ?), "
                        + "CASE WHEN ? THEN now() END, ?)",
                id, TENANT, hoursAgo, confirmed, key));
        putObject(key, "masked".getBytes(StandardCharsets.UTF_8));
        return id;
    }

    private String key(UUID scan) {
        return superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT object_key FROM document_scans WHERE id = ?", String.class, scan));
    }

    @Test
    void removesAnUnconfirmedCopyAfterADayAndKeepsTheRest() throws Exception {
        UUID abandoned = scanWithCopy(25, false);
        UUID confirmed = scanWithCopy(25, true);
        UUID recent = scanWithCopy(1, false);

        sweeper.deleteUnconfirmedCopies();

        assertThat(key(abandoned)).isNull();
        assertThat(exists(TENANT + "/scans/" + abandoned + ".jpg")).isFalse();
        assertThat(key(confirmed)).isEqualTo(TENANT + "/scans/" + confirmed + ".jpg");
        assertThat(exists(key(confirmed))).isTrue();
        assertThat(key(recent)).isNotNull();
        assertThat(exists(key(recent))).isTrue();
    }

    @Test
    void aCopyIsClaimedBeforeItsObjectIsDeleted() {
        UUID abandoned = scanWithCopy(25, false);
        List<String> keyWhileDeleting = new ArrayList<>();

        new ScanCopySweeper(dataSource, txManager, store(k -> keyWhileDeleting.add(key(abandoned))))
                .deleteUnconfirmedCopies();

        // The row no longer pointed at the object by the time it was deleted.
        assertThat(keyWhileDeleting).hasSize(1);
        assertThat(keyWhileDeleting.get(0)).isNull();
    }

    @Test
    void aScanConfirmedAfterTheSweepPickedItKeepsItsCopy() {
        UUID first = scanWithCopy(27, false);
        UUID second = scanWithCopy(26, false);
        List<String> deleted = new ArrayList<>();

        // The clerk saves the second rider while the sweep deletes the first copy.
        new ScanCopySweeper(dataSource, txManager, store(k -> {
            deleted.add(k);
            superAdmin(jdbc -> jdbc.update("UPDATE document_scans SET confirmed_at = now() WHERE id = ?", second));
        })).deleteUnconfirmedCopies();

        assertThat(deleted).containsExactly(TENANT + "/scans/" + first + ".jpg");
        assertThat(key(second)).isEqualTo(TENANT + "/scans/" + second + ".jpg");
    }

    @Test
    void aFailedDeleteDoesNotStopTheSweep() {
        UUID first = scanWithCopy(27, false);
        UUID second = scanWithCopy(26, false);
        List<String> attempted = new ArrayList<>();

        new ScanCopySweeper(dataSource, txManager, store(k -> {
            attempted.add(k);
            throw new IllegalStateException("store down");
        })).deleteUnconfirmedCopies();

        assertThat(attempted).hasSize(2);
        assertThat(key(first)).isNull();
        assertThat(key(second)).isNull();
    }
}
