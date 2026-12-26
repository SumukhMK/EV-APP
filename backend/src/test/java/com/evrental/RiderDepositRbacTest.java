package com.evrental;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class RiderDepositRbacTest extends RiderTestBase {

    private String onboardWithPartialDeposit(String token) throws Exception {
        String response = mvc.perform(post("/api/v1/riders")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ONBOARD_BODY.replace("\"depositPaid\":300000", "\"depositPaid\":100000")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.id");
    }

    @Test
    void reportsActualOnboardingPaymentSeparatelyFromPlan() throws Exception {
        String token = tokenFor(ADMIN_EMAIL);
        String riderCode = onboardWithPartialDeposit(token);

        mvc.perform(get("/api/v1/riders/" + riderCode).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depositPlan").value(300000))
                .andExpect(jsonPath("$.availableDepositBalance").value(100000));
    }

    @Test
    void anAdminCanTopUpAnOnboardedDepositWithoutRecordingASecondPaymentOnRetry() throws Exception {
        String token = tokenFor(ADMIN_EMAIL);
        String riderCode = onboardWithPartialDeposit(token);
        String topUp = """
                {"amount":50000,"reference":"%s"}
                """.formatted(UUID.randomUUID());
        deposit(token, riderCode, "top-ups", topUp).andExpect(status().isNoContent());
        deposit(token, riderCode, "top-ups", topUp).andExpect(status().isNoContent());
        deposit(token, riderCode, "top-ups", topUp.replace("50000", "60000"))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/v1/riders/" + riderCode).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depositPlan").value(300000))
                .andExpect(jsonPath("$.availableDepositBalance").value(150000));

        Long topUps = superAdmin(jdbc -> jdbc.queryForObject("""
                SELECT count(*) FROM rider_deposit_entries e
                  JOIN riders r ON r.tenant_id = e.tenant_id AND r.id = e.rider_id
                 WHERE r.tenant_id = ? AND r.rider_code = ? AND e.kind = 'TOP_UP'
                """, Long.class, TENANT, riderCode));
        assertThat(topUps).isEqualTo(1L);

        String depositLines = "$.lines[?(@.kind == 'DEPOSIT_TOP_UP')]";
        mvc.perform(get("/api/v1/payments/riders/" + riderCode + "/account")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath(depositLines, org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath(depositLines + ".note").value("Paid for deposit top-up"))
                .andExpect(jsonPath(depositLines + ".amount").value(50000))
                .andExpect(jsonPath(depositLines + ".balance").value(0))
                .andExpect(jsonPath("$.lines[0].paymentId").doesNotExist())
                .andExpect(jsonPath("$.paid").value(0))
                .andExpect(jsonPath("$.owes").value(0));

        String topUpEvents = "$.content[?(@.action == 'Deposit top-up recorded')]";
        mvc.perform(get("/api/v1/audit").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath(topUpEvents, org.hamcrest.Matchers.hasSize(1)))
                .andExpect(jsonPath(topUpEvents + ".actor").value("Meenakshi Iyer"))
                .andExpect(jsonPath(topUpEvents + ".entity").value("Rider · " + riderCode))
                .andExpect(jsonPath(topUpEvents + ".after").value("Received ₹500"))
                .andExpect(jsonPath(topUpEvents + ".occurredAt").isNotEmpty());

        mvc.perform(get("/api/v1/audit")
                        .header("Authorization", "Bearer " + tokenFor(OTHER_FLEET_ADMIN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(topUpEvents).isEmpty());

        mvc.perform(get("/api/v1/audit").header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)))
                .andExpect(status().isForbidden());
    }

    @Test
    void onlyAdminsCanWriteAndTheyCannotReadOrWriteAnotherFleetsRider() throws Exception {
        String staff = tokenFor(STAFF_EMAIL);
        String admin = tokenFor(ADMIN_EMAIL);
        String topUp = """
                {"amount":50000,"reference":"%s"}
                """.formatted(UUID.randomUUID());
        deposit(staff, RIDER_A_CODE, "top-ups", topUp).andExpect(status().isForbidden());
        deposit(admin, RIDER_B_CODE, "top-ups", topUp).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/riders/" + RIDER_B_CODE).header("Authorization", "Bearer " + admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void refusesInvalidTopUpAmounts() throws Exception {
        String admin = tokenFor(ADMIN_EMAIL);
        String riderCode = onboardWithPartialDeposit(admin);
        for (String invalid : new String[] {"0", "-100", "100.5", "101", "200100"}) {
            deposit(admin, riderCode, "top-ups", """
                    {"amount":%s,"reference":"%s"}
                    """.formatted(invalid, UUID.randomUUID()))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.field").value("amount"));
        }
    }

    private ResultActions deposit(String token, String rider, String path, String body) throws Exception {
        return mvc.perform(post("/api/v1/riders/" + rider + "/deposit/" + path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
