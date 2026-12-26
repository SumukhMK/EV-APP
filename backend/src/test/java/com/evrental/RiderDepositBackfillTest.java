package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class RiderDepositBackfillTest extends RiderTestBase {

    @Test
    void restoresRecordedPlanAndPaymentWithoutAnOperatorAction() throws Exception {
        superAdmin(jdbc -> {
            jdbc.update("UPDATE riders SET deposit_paid_paise = 100000 WHERE id = ?", RIDER_A);
            var migration = new ResourceDatabasePopulator(
                    new ClassPathResource("db/migration/V037__carry_forward_recorded_deposits.sql"));
            jdbc.execute((ConnectionCallback<Void>) connection -> {
                migration.populate(connection);
                migration.populate(connection);
                return null;
            });
            Long entries = jdbc.queryForObject("""
                    SELECT count(*) FROM rider_deposit_entries WHERE rider_id = ?
                    """, Long.class, RIDER_A);
            assertThat(entries).isEqualTo(1L);
            return null;
        });

        mvc.perform(get("/api/v1/riders/" + RIDER_A_CODE)
                        .header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depositPlan").value(300000))
                .andExpect(jsonPath("$.availableDepositBalance").value(100000));

        mvc.perform(get("/api/v1/riders/" + RIDER_B_CODE)
                        .header("Authorization", "Bearer " + tokenFor(OTHER_FLEET_ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableDepositBalance").doesNotExist());
    }
}
