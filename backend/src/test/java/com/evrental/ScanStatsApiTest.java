package com.evrental;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The accuracy numbers: who may read them, what counts as right first time, and tenant scoping. */
class ScanStatsApiTest extends ScanTestBase {

    private void seed(UUID tenant, String source, boolean confirmed, String edited, String createdAgo) {
        superAdmin(jdbc -> jdbc.update(
                "INSERT INTO document_scans (tenant_id, kind, source, fields_found, duration_ms, created_at, "
                        + "confirmed_at, edited_fields) VALUES (?, 'AADHAAR', ?, ARRAY['name'], 5, "
                        + "now() - ?::interval, " + (confirmed ? "now()" : "NULL") + ", "
                        + "string_to_array(?, ','))",
                tenant, source, createdAgo, edited));
    }

    @Test
    void rateIsFirstTimeRightOverConfirmed() throws Exception {
        seed(TENANT, "SECURE_QR", true, "", "1 day");
        seed(TENANT, "SECURE_QR", true, "", "1 day");
        seed(TENANT, "SECURE_QR", true, "", "1 day");
        seed(TENANT, "SECURE_QR", true, "name", "1 day");
        seed(TENANT, "SECURE_QR", false, null, "1 day");
        seed(TENANT, "SECURE_QR", true, "", "60 days");
        seed(TENANT, "OCR", false, null, "1 day");
        seed(OTHER_TENANT, "SECURE_QR", true, "", "1 day");

        mvc.perform(get("/api/v1/scans/stats").header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(30))
                .andExpect(jsonPath("$.stats.length()").value(2))
                .andExpect(jsonPath("$.stats[?(@.source=='SECURE_QR')].scans").value(5))
                .andExpect(jsonPath("$.stats[?(@.source=='SECURE_QR')].confirmed").value(4))
                .andExpect(jsonPath("$.stats[?(@.source=='SECURE_QR')].firstTimeRight").value(3))
                .andExpect(jsonPath("$.stats[?(@.source=='SECURE_QR')].rate").value(0.75))
                .andExpect(jsonPath("$.stats[?(@.source=='OCR')].confirmed").value(0))
                .andExpect(jsonPath("$.stats[?(@.source=='OCR')].rate").value((Object) null));
    }

    @Test
    void windowIsWidenedByDays() throws Exception {
        seed(TENANT, "SECURE_QR", true, "", "60 days");
        mvc.perform(get("/api/v1/scans/stats?days=90")
                        .header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats[0].scans").value(1));
    }

    @Test
    void staffAreRefused() throws Exception {
        mvc.perform(get("/api/v1/scans/stats").header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isForbidden());
    }

    @Test
    void daysOutOfRangeIs422() throws Exception {
        for (String days : new String[] {"0", "366", "-5"}) {
            mvc.perform(get("/api/v1/scans/stats?days=" + days)
                            .header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)))
                    .andExpect(status().isUnprocessableContent());
        }
    }
}
