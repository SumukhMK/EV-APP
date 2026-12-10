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
        assertThat(download(mine, token).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray())
                .isEqualTo(first);
        assertThat(issued(mine)).isEqualTo(timestamp);
        mvc.perform(post("/api/v1/payments/collections/" + mine + "/reverse")
                        .header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Recorded in error\"}")).andExpect(status().isOk());
        download(mine, token).andExpect(status().isConflict());
    }
}
