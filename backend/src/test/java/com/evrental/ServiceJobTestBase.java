package com.evrental;

import com.evrental.common.AadhaarCipher;
import com.evrental.vehicle.VehicleState;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * The fixture every service-job test needs: one tenant, one of each role, and
 * a bike on the road to take into the workshop.
 *
 * <p>Deliberately a sibling of VehicleTestBase rather than a subclass. The two
 * seed overlapping tables and a shared parent would mean one test's cleanup
 * deciding another's fixture — the kind of coupling that makes a failure in
 * one suite show up in the other.
 */
@AutoConfigureMockMvc
public abstract class ServiceJobTestBase extends PostgresTestBase {

    private static final Logger log = LoggerFactory.getLogger(ServiceJobTestBase.class);

    protected static final UUID TENANT = UUID.fromString("e0000000-0000-0000-0000-00000000000e");
    protected static final UUID OTHER_TENANT = UUID.fromString("f0000000-0000-0000-0000-00000000000f");
    protected static final String PASSWORD = "test-password-123";
    protected static final String ADMIN_EMAIL = "service-admin@g1mobility.in";
    protected static final String STAFF_EMAIL = "service-staff@g1mobility.in";
    protected static final String MANAGER_EMAIL = "service-manager@g1mobility.in";

    /**
     * The rider the S4/S6 tests put on a bike. V008 made service_jobs.rider_id
     * a real foreign key, so a job that names a rider must name one that
     * exists — a random UUID would now fail the insert.
     */
    protected static final UUID RIDER_ID = UUID.fromString("e0000000-0000-0000-0000-000000000001");
    /** The user-facing code for RIDER_ID. */
    protected static final String RIDER_CODE = "R01";

    /** The nine checks, all clear. Tests that want a failure flip one. */
    protected static final String ALL_CHECKS_PASS = """
            {"brakes":true,"tyres":true,"battery":true,"lights":true,"horn":true,
             "mirrors":true,"throttle":true,"frame":true,"roadtest":true}""";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected PlatformTransactionManager txManager;

    @Autowired
    protected AadhaarCipher aadhaarCipher;

    @Autowired
    @Qualifier("applicationTaskExecutor")
    private Executor asyncExecutor;

    protected UUID adminUserId;
    protected UUID vehicleId;

    @BeforeEach
    void seedTenantUsersAndBike() throws InterruptedException {
        // A previous test's close hands the charge to the @Async listener. A
        // DEPOSIT charge locks the rider row (FOR UPDATE) to take from the
        // deposit, and the sweep below deletes riders and tenants: run both at
        // once and Postgres reports a deadlock. Let that work finish first.
        awaitAsyncWork();
        try {
            seedTenantUsersAndBikeOnce();
        } catch (DataIntegrityViolationException lateCharge) {
            // A charge raised by a previous test's close landed between the
            // rider_charges sweep and the service_jobs delete, failing the FK.
            // The violation aborted that transaction — nothing more can run on
            // it — so the whole seed runs again on a fresh one.
            log.warn("Service-job cleanup: a late async charge failed the service_jobs "
                    + "delete; re-seeding on a fresh transaction");
            seedTenantUsersAndBikeOnce();
        }
    }

    private void awaitAsyncWork() throws InterruptedException {
        if (!(asyncExecutor instanceof ThreadPoolTaskExecutor pool)) {
            return;
        }
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(10).toNanos();
        while ((pool.getActiveCount() > 0 || !pool.getThreadPoolExecutor().getQueue().isEmpty())
                && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
    }

    private void seedTenantUsersAndBikeOnce() {
        superAdmin(jdbc -> {
            // Children first: every one of these references service_jobs, and
            // service_jobs references vehicles and tenants.
            // rider_charges references service_jobs, so it goes first of all.
            jdbc.update("DELETE FROM rider_charges WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM qc_inspections WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM service_job_items WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM service_job_events WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            // The charge listener is @Async: a charge raised by a previous
            // test's close can land between the sweep above and this delete,
            // which would fail the FK. The violation aborts this transaction,
            // so the caller retries the whole seed on a fresh one.
            jdbc.update("DELETE FROM service_jobs WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            // service_jobs now references riders (V008), so riders go after jobs.
            // The change log holds a foreign key to the rider it describes.
            jdbc.update("DELETE FROM rider_login_resets WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM rider_plan_changes WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            // A held bike's QC test puts an assignment on a rider; it goes before the rider.
            jdbc.update("DELETE FROM assignments WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            // A test that opens the payment run leaves a weekly bill on the rider.
            jdbc.update("DELETE FROM payment_collections WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM payment_periods WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM riders WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM vehicle_lifecycle_events WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM vehicles WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM refresh_tokens WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            // Same for the role log and the user it describes.
            jdbc.update("DELETE FROM user_role_changes");
            jdbc.update("DELETE FROM users WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            // Reference data holds a foreign key to the tenant, so it goes first.
            jdbc.update("DELETE FROM hubs WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM vehicle_models WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM rider_code_counters WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM job_code_counters WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("DELETE FROM tenants WHERE id IN (?, ?)", TENANT, OTHER_TENANT);
            jdbc.update("INSERT INTO tenants (id, name, slug, status) "
                    + "VALUES (?, 'Service Co', 'service-co', 'ACTIVE')", TENANT);
            jdbc.update("INSERT INTO tenants (id, name, slug, status) "
                    + "VALUES (?, 'Other Co', 'other-co', 'ACTIVE')", OTHER_TENANT);
            jdbc.update("INSERT INTO users (tenant_id, name, email, password_hash, role, status) "
                    + "VALUES (?, 'Meenakshi Iyer', ?, ?, 'FLEET_ADMIN', 'ACTIVE')",
                    TENANT, ADMIN_EMAIL, passwordEncoder.encode(PASSWORD));
            jdbc.update("INSERT INTO users (tenant_id, name, email, password_hash, role, status) "
                    + "VALUES (?, 'Dhananjay', ?, ?, 'FLEET_STAFF', 'ACTIVE')",
                    TENANT, STAFF_EMAIL, passwordEncoder.encode(PASSWORD));
            jdbc.update("INSERT INTO users (tenant_id, name, email, password_hash, role, status) "
                    + "VALUES (?, 'Abhinandan', ?, ?, 'SERVICE_MANAGER', 'ACTIVE')",
                    TENANT, MANAGER_EMAIL, passwordEncoder.encode(PASSWORD));
            jdbc.update("INSERT INTO riders (id, rider_code, tenant_id, name, phone, status, kyc_status, "
                    + "plan_amount_paise, deposit_held_paise, billing_day, payment_day, payment_mode, "
                    + "platform, onboarded_on, aadhaar_encrypted) "
                    + "VALUES (?, ?, ?, 'Test Rider', '9000000001', 'ACTIVE', 'PENDING', "
                    + "175000, 300000, 'MONDAY', 'MONDAY', 'UPI', 'Zomato', CURRENT_DATE, ?)",
                    RIDER_ID, RIDER_CODE, TENANT, aadhaarCipher.encrypt("999988887777"));
            jdbc.update("UPDATE riders SET deposit_plan_paise = 300000 WHERE id = ?", RIDER_ID);
            jdbc.update("""
                    INSERT INTO rider_deposit_entries (tenant_id, rider_id, kind, source_id, amount_paise, recorded_at)
                    VALUES (?, ?, 'OPENING', ?, 300000, now())
                    """, TENANT, RIDER_ID, RIDER_ID);
            jdbc.update("INSERT INTO rider_code_counters (tenant_id, next_no) VALUES (?, 2)", TENANT);
            return null;
        });
        adminUserId = superAdmin(jdbc ->
                jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, ADMIN_EMAIL));
        vehicleId = insertVehicle(TENANT, "BLRSS0428", "CHASSIS0428", VehicleState.DEPLOYED);
    }

    protected UUID insertVehicle(UUID tenantId, String registryId, String chassis, VehicleState state) {
        return superAdmin(jdbc -> jdbc.queryForObject(
                "INSERT INTO vehicles (tenant_id, registry_id, chassis_number, make, model, "
                        + "battery_type, battery_vendor, hub, state, inducted_on) "
                        + "VALUES (?, ?, ?, 'e-Sprinto', 'Eagle 2', 'Yuma', 'Yuma', 'Koramangala', ?, "
                        + "CURRENT_DATE) RETURNING id",
                UUID.class, tenantId, registryId, chassis, state.name()));
    }

    protected VehicleState stateOf(UUID vehicleId) {
        return VehicleState.valueOf(superAdmin(jdbc ->
                jdbc.queryForObject("SELECT state FROM vehicles WHERE id = ?", String.class, vehicleId)));
    }

    /** Runs service code with this test's tenant set, as the filter would. */
    protected <T> T asTenant(Supplier<T> work) {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        return tx.execute(status -> {
            new JdbcTemplate(dataSource).queryForObject(
                    "SELECT set_config('app.tenant_id', ?, true)", String.class, TENANT.toString());
            return work.get();
        });
    }

    protected String riderCode(UUID riderId) {
        if (RIDER_ID.equals(riderId)) {
            return RIDER_CODE;
        }
        return superAdmin(jdbc -> jdbc.queryForObject(
                "SELECT rider_code FROM riders WHERE id = ?", String.class, riderId));
    }

    /** A bearer token for the given account, through the real login endpoint. */
    protected String tokenFor(String email) throws Exception {
        String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/auth/login")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body).get("accessToken").asString();
    }

    /** Opens a job with no rider on the bike — a walk-in or a yard find. */
    /** Opens a job and returns its code ("J01"), which is what the API names a job by. */
    protected String openJob(String token, String registryId, String damage) throws Exception {
        return openJob(token, registryId, damage, null);
    }

    /**
     * Opens a job, optionally with the rider who handed the bike back.
     *
     * <p>The rider matters at closing time: billing RIDER or DEPOSIT when
     * nobody is on the bike bills nobody, and the service refuses it.
     */
    protected String openJob(String token, String registryId, String damage, UUID riderId) throws Exception {
        // The wire names a rider by code, never by the row's UUID — the same
        // contract the assignment endpoints keep. The only rider these tests
        // know is RIDER_ID, whose code is RIDER_CODE.
        String riderCode = riderId == null ? null : RIDER_CODE;
        String body = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/v1/service/jobs")
                        .header("Authorization", "Bearer " + token)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        // QRT: a Hub Service intake the desk may file on any bike.
                        // DEBOARD now asks the bike to really be back (V019), which
                        // is the facade's job mid-return, not this helper's.
                        .content("""
                                 {"vehicleId":"%s","source":"QRT","damageCategory":"%s",
                                  "damageNotes":"Scratched left panel"%s}
                                 """.formatted(registryId, damage,
                                        riderCode == null ? "" : ",\"riderId\":\"" + riderCode + "\"")))
                .andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(body).get("id").asString();
    }

    /** Puts RIDER_ID on a bike, which is what a Walk-in & RSA card needs to exist. */
    protected void holdBike(UUID vehicleId) {
        superAdmin(jdbc -> jdbc.update(
                "INSERT INTO assignments (tenant_id, rider_id, vehicle_id, started_on) "
                        + "VALUES (?, ?, ?, CURRENT_DATE - 30)",
                TENANT, RIDER_ID, vehicleId));
    }

    /** Arranges and inspects rows across tenants, which RLS otherwise hides. */
    protected <T> T superAdmin(java.util.function.Function<JdbcTemplate, T> work) {
        try (Connection conn = dataSource.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement("SELECT set_config('app.tenant_id', '*', true)")) {
                ps.execute();
            }
            T result = work.apply(new JdbcTemplate(
                    new org.springframework.jdbc.datasource.SingleConnectionDataSource(conn, true)));
            conn.commit();
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }
}
