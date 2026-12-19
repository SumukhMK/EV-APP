package com.evrental;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RiderLoginResetTest extends RiderTestBase {
    private static final String RIDER_EMAIL = "reset-rider@test.invalid";
    private static final String NEW_EMAIL = "reset-rider-new@test.invalid";
    private static final String NEW_PASSWORD = "brand-new-password-9";

    @Test
    void adminResetReplacesEmailAndPasswordRevokesSessionsAndRecordsTheReset() throws Exception {
        String admin = "Bearer " + tokenFor(ADMIN_EMAIL);
        mvc.perform(put(loginPath()).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(NEW_EMAIL, NEW_PASSWORD))).andExpect(status().isConflict());

        mvc.perform(post(loginPath()).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(RIDER_EMAIL, PASSWORD))).andExpect(status().isNoContent());
        JsonNode session = riderLogin(RIDER_EMAIL, PASSWORD);

        mvc.perform(get(loginPath()).header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(RIDER_EMAIL));
        mvc.perform(put(loginPath()).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(NEW_EMAIL, NEW_PASSWORD))).andExpect(status().isNoContent());

        // The phone holding the old session cannot renew it.
        mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"%s\"}".formatted(session.get("refreshToken").asString())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(login(RIDER_EMAIL, PASSWORD))).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(login(NEW_EMAIL, PASSWORD))).andExpect(status().isUnauthorized());
        JsonNode renewed = riderLogin(NEW_EMAIL, NEW_PASSWORD);
        mvc.perform(get("/api/v1/rider/me").header("Authorization", "Bearer " + renewed.get("accessToken").asString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rider.id").value(RIDER_A_CODE));

        Integer resets = superAdmin(jdbc -> jdbc.queryForObject("""
                SELECT count(*) FROM rider_login_resets
                WHERE rider_id = ? AND from_email = ? AND to_email = ?
                """, Integer.class, RIDER_A, RIDER_EMAIL, NEW_EMAIL));
        assertThat(resets).isEqualTo(1);
        mvc.perform(get("/api/v1/audit").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.action == 'Rider login reset')].after").value(NEW_EMAIL));
    }

    @Test
    void resetRefusesStaffAnEmailInUseAndAnOverlongPassword() throws Exception {
        String admin = "Bearer " + tokenFor(ADMIN_EMAIL);
        mvc.perform(post(loginPath()).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(RIDER_EMAIL, PASSWORD))).andExpect(status().isNoContent());

        String staff = "Bearer " + tokenFor(STAFF_EMAIL);
        mvc.perform(get(loginPath()).header("Authorization", staff)).andExpect(status().isForbidden());
        mvc.perform(put(loginPath()).header("Authorization", staff).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(NEW_EMAIL, NEW_PASSWORD))).andExpect(status().isForbidden());

        // Another fleet's admin cannot see this rider at all.
        mvc.perform(put(loginPath()).header("Authorization", "Bearer " + tokenFor(OTHER_FLEET_ADMIN_EMAIL))
                .contentType(MediaType.APPLICATION_JSON).content(credentials(NEW_EMAIL, NEW_PASSWORD)))
                .andExpect(status().isNotFound());

        mvc.perform(put(loginPath()).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(OTHER_FLEET_ADMIN_EMAIL, NEW_PASSWORD)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.field").value("email"));
        mvc.perform(put(loginPath()).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(credentials(NEW_EMAIL, "é".repeat(40))))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.field").value("password"));

        // Nothing changed: the original sign-in still works.
        riderLogin(RIDER_EMAIL, PASSWORD);
    }

    private static String loginPath() {
        return "/api/v1/riders/" + RIDER_A_CODE + "/login";
    }

    private JsonNode riderLogin(String email, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(login(email, password))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body);
    }

    private static String credentials(String email, String password) {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }

    private static String login(String email, String password) {
        return """
                {"email":"%s","password":"%s","role":"RIDER"}
                """.formatted(email, password);
    }
}
