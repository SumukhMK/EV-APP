package com.evrental;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RiderReceiptDownloadTest extends PaymentRunTestBase {
    @Test
    void concurrentLegacyDownloadsStoreOneImmutableTenantIsolatedDocument() throws Exception {
        String token = riderToken();
        UUID mine = payment(TENANT, MONDAY_RIDER, "RCPT-2026-123459");
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<byte[]> request = () -> download(mine, token)
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            var requests = pool.invokeAll(java.util.List.of(request, request));
            assertThat(requests.getFirst().get()).isEqualTo(requests.getLast().get());
        }
        assertThat(this.<Integer>superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM payment_receipt_documents WHERE payment_id = ?", Integer.class, mine))).isEqualTo(1);
        assertThat(this.<Boolean>superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT relrowsecurity AND relforcerowsecurity FROM pg_class WHERE relname = 'payment_receipt_documents'",
                Boolean.class))).isTrue();
        // Application-role connection, with the rival tenant set: no application WHERE guard.
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
                statement.setString(1, OTHER_TENANT.toString());
                statement.execute();
            }
            try (var statement = connection.prepareStatement("SELECT count(*) FROM payment_receipt_documents WHERE payment_id = ?")) {
                statement.setObject(1, mine);
                var rows = statement.executeQuery();
                rows.next();
                assertThat(rows.getInt(1)).isZero();
            }
            connection.rollback();
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> superAdmin(jdbc -> jdbc.update(
                "UPDATE payment_receipt_documents SET filename = 'changed.pdf' WHERE payment_id = ?", mine)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        UUID rival = payment(OTHER_TENANT, RIVAL_RIDER, "RCPT-2026-123460");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> superAdmin(jdbc -> jdbc.update(
                "INSERT INTO payment_receipt_documents VALUES (?, ?, 'wrong.pdf', ?, now())",
                rival, TENANT, "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII))))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> superAdmin(jdbc -> jdbc.update(
                "INSERT INTO payment_receipt_documents VALUES (?, ?, 'invalid.pdf', ?, now())",
                rival, OTHER_TENANT, new byte[0])))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    private UUID payment(UUID tenant, UUID rider, String receipt) {
        return superAdmin(jdbc -> jdbc.queryForObject("""
                INSERT INTO payment_collections (tenant_id,rider_id,amount_paise,method,collected_on,receipt_no)
                VALUES (?, ?, 75000, 'UPI', now(), ?) RETURNING id
                """, UUID.class, tenant, rider, receipt));
    }

    private String riderToken() throws Exception {
        superAdmin(jdbc -> {
            UUID login = jdbc.queryForObject("UPDATE users SET role = 'RIDER' WHERE email = ? RETURNING id",
                    UUID.class, STAFF_EMAIL);
            return jdbc.update("UPDATE riders SET login_user_id = ? WHERE id = ?", login, MONDAY_RIDER);
        });
        String credentials = """
                {"email":"%s","password":"%s","role":"RIDER"}
                """.formatted(STAFF_EMAIL, PASSWORD);
        var response = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(credentials)).andExpect(status().isOk()).andReturn().getResponse();
        return new ObjectMapper().readTree(response.getContentAsString()).get("accessToken").asString();
    }

    private ResultActions download(UUID id, String token) throws Exception {
        return mvc.perform(post("/api/v1/rider/me/payments/" + id + "/receipt")
                .header("Authorization", "Bearer " + token));
    }

    private java.time.Instant issued(UUID id) {
        return superAdmin(jdbc -> jdbc.queryForObject("SELECT receipt_issued_at FROM payment_collections WHERE id = ?",
                java.sql.Timestamp.class, id)).toInstant();
    }

    @Test
    void onlyTheOwnerCanDownloadAndReprintsKeepFirstIssueTime() throws Exception {
        String token = riderToken();
        UUID mine = payment(TENANT, MONDAY_RIDER, "RCPT-2026-123456");
        download(payment(TENANT, CHARGED_RIDER, "RCPT-2026-123457"), token).andExpect(status().isNotFound());
        download(payment(OTHER_TENANT, RIVAL_RIDER, "RCPT-2026-123456"), token).andExpect(status().isNotFound());
        download(mine, tokenFor(ADMIN_EMAIL)).andExpect(status().isForbidden());
        download(payment(TENANT, MONDAY_RIDER, null), token).andExpect(status().isConflict());
        var first = download(mine, token).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"RCPT-2026-123456.pdf\""))
                .andReturn().getResponse().getContentAsByteArray();
        var timestamp = issued(mine);
        // A receipt is a historical snapshot, even after the rider profile changes.
        superAdmin(jdbc -> jdbc.update("UPDATE riders SET name = 'Updated rider name' WHERE id = ?", MONDAY_RIDER));
        assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                        "/api/v1/payments/collections/" + mine + "/receipt")
                        .header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).isEqualTo(first);
        assertThat(download(mine, token).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray())
                .isEqualTo(first);
        assertThat(issued(mine)).isEqualTo(timestamp);
        assertThat(this.<Integer>superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT count(*) FROM payment_receipt_documents WHERE payment_id = ?", Integer.class, mine))).isEqualTo(1);
        assertThat(this.<byte[]>superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT pdf_bytes FROM payment_receipt_documents WHERE payment_id = ?", byte[].class, mine))).isEqualTo(first);
        mvc.perform(post("/api/v1/payments/collections/" + mine + "/reverse")
                        .header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Recorded in error\"}")).andExpect(status().isOk());
        download(mine, token).andExpect(status().isConflict());
    }
}
