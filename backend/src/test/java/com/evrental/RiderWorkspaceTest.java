package com.evrental;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RiderWorkspaceTest extends RiderTestBase {
    @Test
    void sameTenantRidersReadOnlyTheirOwnRentalAndCannotOpenStaffEndpoints() throws Exception {
        String first = "first-rider@test.invalid";
        String second = "second-rider@test.invalid";
        superAdmin(jdbc -> {
            UUID secondId = UUID.randomUUID();
            insertRider(jdbc, secondId, "R02", TENANT, "Second Rider", "9123456790", "ACTIVE", "PENDING",
                    150000, 300000, "MONDAY", "MONDAY", "UPI", "Zomato", "111122223334");
            return null;
        });
        mvc.perform(post("/api/v1/riders/" + RIDER_A_CODE + "/login")
                .header("Authorization", "Bearer " + tokenFor(STAFF_EMAIL)).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"%s"}
                        """.formatted(first, PASSWORD))).andExpect(status().isForbidden());
        String admin = "Bearer " + tokenFor(ADMIN_EMAIL);
        for (String email : new String[]{first, second}) {
            mvc.perform(post("/api/v1/riders/" + (email.equals(first) ? RIDER_A_CODE : "R02") + "/login")
                    .header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"email":"%s","password":"%s"}
                            """.formatted(email, PASSWORD))).andExpect(status().isNoContent());
        }
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(login(first, "SUPER_ADMIN"))).andExpect(status().isUnauthorized());
        for (String email : new String[]{first, second}) {
            String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content(login(email, "RIDER"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            String bearer = "Bearer " + new ObjectMapper().readTree(body).get("accessToken").asString();
            mvc.perform(get("/api/v1/rider/me").param("riderId", email.equals(first) ? "R02" : "R01")
                    .header("Authorization", bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.rider.id").value(email.equals(first) ? RIDER_A_CODE : "R02"));
            mvc.perform(post("/api/v1/rider/me/tickets").header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON).content("""
                            {"type":"SERVICE","damage":"NONE","issue":"Brake inspection"}
                            """)).andExpect(status().isUnprocessableContent());
            mvc.perform(get("/api/v1/riders").header("Authorization", bearer)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/users").header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/v1/rider/me").header("Authorization", "Bearer " + tokenFor(ADMIN_EMAIL)))
                .andExpect(status().isForbidden());
    }

    private String login(String email, String role) {
        return """
                {"email":"%s","password":"%s","role":"%s"}
                """.formatted(email, PASSWORD, role);
    }
}
