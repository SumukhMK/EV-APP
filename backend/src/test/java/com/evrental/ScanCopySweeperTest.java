package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;

import com.evrental.scan.ScanCopySweeper;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The nightly sweep of copies whose scan nobody confirmed (C28). */
class ScanCopySweeperTest extends ScanStorageTestBase {

    @Autowired
    private ScanCopySweeper sweeper;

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
}
