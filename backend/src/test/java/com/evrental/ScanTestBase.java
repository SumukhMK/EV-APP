package com.evrental;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.function.Function;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

/**
 * The fixture every scan test needs: two tenants, each with the accounts the
 * tests act on.
 *
 * <p>Own tenant ids (5c00…), not any range another base uses, so one test
 * class's cleanup never decides another fixture's rows.
 */
@AutoConfigureMockMvc
public abstract class ScanTestBase extends PostgresTestBase {

    protected static final UUID TENANT = UUID.fromString("5c000000-0000-0000-0000-000000000001");
    protected static final UUID OTHER_TENANT = UUID.fromString("5c000000-0000-0000-0000-000000000002");

    protected static final String PASSWORD = "test-password-123";
    protected static final String ADMIN_EMAIL = "scans-admin@g1mobility.in";
    protected static final String STAFF_EMAIL = "scans-staff@g1mobility.in";
    protected static final String SERVICE_MANAGER_EMAIL = "scans-service@g1mobility.in";
    protected static final String OTHER_FLEET_ADMIN_EMAIL = "scans-other-admin@g1mobility.in";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @BeforeEach
    void seedTenantsAndUsers() {
        superAdmin(jdbc -> {
            // document_access references scans, riders and users; document_scans
            // references both the tenant and the user who scanned.
            jdbc.update("DELETE FROM document_access WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM document_scans WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM riders WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM vehicles WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM refresh_tokens WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM users WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM tenants WHERE id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("INSERT INTO tenants (id, name, slug, status) "
                    + "VALUES (?, 'Scans Co', 'scans-co', 'ACTIVE')", TENANT);
            jdbc.update("INSERT INTO tenants (id, name, slug, status) "
                    + "VALUES (?, 'Rival Scans Co', 'rival-scans-co', 'ACTIVE')", OTHER_TENANT);
            insertUser(jdbc, TENANT, "Meenakshi Iyer", ADMIN_EMAIL, "FLEET_ADMIN");
            insertUser(jdbc, TENANT, "Dhananjay", STAFF_EMAIL, "FLEET_STAFF");
            insertUser(jdbc, TENANT, "Abhinandan", SERVICE_MANAGER_EMAIL, "SERVICE_MANAGER");
            insertUser(jdbc, OTHER_TENANT, "Rival Admin", OTHER_FLEET_ADMIN_EMAIL, "FLEET_ADMIN");
            return null;
        });
    }

    private void insertUser(JdbcTemplate jdbc, UUID tenantId, String name, String email, String role) {
        jdbc.update("INSERT INTO users (tenant_id, name, email, password_hash, role, status) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                tenantId, name, email, passwordEncoder.encode(PASSWORD), role);
    }

    /** A bearer token for the given account, obtained through the real login endpoint. */
    protected String tokenFor(String email) throws Exception {
        String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/auth/login")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body).get("accessToken").asString();
    }

    /** Arranges and inspects rows across tenants, which RLS otherwise hides from the test. */
    protected <T> T superAdmin(Function<JdbcTemplate, T> work) {
        return as("*", work);
    }

    /** Runs the work as one tenant would see the data, under row-level security. */
    protected <T> T asTenant(UUID tenantId, Function<JdbcTemplate, T> work) {
        return as(tenantId.toString(), work);
    }

    private <T> T as(String tenant, Function<JdbcTemplate, T> work) {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.tenant_id', ?, true)")) {
                ps.setString(1, tenant);
                ps.execute();
            }
            T result = work.apply(new JdbcTemplate(new SingleConnectionDataSource(conn, true)));
            conn.commit();
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }
}
