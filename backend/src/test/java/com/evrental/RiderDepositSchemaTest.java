package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RiderDepositSchemaTest extends RiderTestBase {

    @Test
    void tenantPolicyAndCompositeForeignKeyProtectEntries() {
        superAdmin(jdbc -> {
            jdbc.update("""
                    INSERT INTO rider_deposit_entries (tenant_id, rider_id, kind, source_id, amount_paise, recorded_at)
                    VALUES (?, ?, 'OPENING', ?, 10000, now())
                    """, TENANT, RIDER_A, RIDER_A);
            jdbc.queryForObject("SELECT set_config('app.tenant_id', ?, true)", String.class, OTHER_TENANT.toString());
            Long visible = jdbc.queryForObject("SELECT count(*) FROM rider_deposit_entries WHERE rider_id = ?",
                    Long.class, RIDER_A);
            assertThat(visible).isZero();
            return null;
        });
        assertThatThrownBy(() -> superAdmin(jdbc -> jdbc.update("""
                INSERT INTO rider_deposit_entries (tenant_id, rider_id, kind, source_id, amount_paise, recorded_at)
                VALUES (?, ?, 'TOP_UP', ?, 10000, now())
                """, OTHER_TENANT, RIDER_A, UUID.randomUUID())))
                .hasMessageContaining("foreign key");
        assertThatThrownBy(() -> superAdmin(jdbc -> jdbc.update(
                "UPDATE rider_deposit_entries SET amount_paise = 0 WHERE rider_id = ?", RIDER_A)))
                .hasMessageContaining("Deposit entries cannot be changed");
        assertThatThrownBy(() -> superAdmin(jdbc -> jdbc.update(
                "DELETE FROM rider_deposit_entries WHERE rider_id = ?", RIDER_A)))
                .hasMessageContaining("Deposit entries cannot be changed");
    }
}
