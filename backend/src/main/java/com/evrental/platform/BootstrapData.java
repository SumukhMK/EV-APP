package com.evrental.platform;

import com.evrental.user.User;
import com.evrental.user.UserRepository;
import com.evrental.user.UserRole;
import com.evrental.user.UserStatus;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * The first admin, created at boot — the "a first admin user to log in as"
 * item from WORK_SPLIT.md.
 *
 * <p>Deliberately not a Flyway migration: a committed password hash is a
 * committed credential. Instead the runner reads the account from the
 * environment (local defaults in application-local.yml) and creates it only if
 * missing, so it is idempotent and a deployed environment can provision its
 * first admin the same way. When {@code app.bootstrap.admin-email} is empty the
 * runner does nothing — an environment that already has admins leaves it unset.
 *
 * <p>The local profile also seeds the four demo personas the frontend's persona
 * switch uses (session.tsx), so each role can actually be logged into. The
 * super admin is the platform admin above; the other three belong to a demo
 * tenant, G1 Mobility.
 *
 * <p>All of it runs under the super-admin sentinel: creating tenants and users
 * is a cross-tenant write, and RLS would refuse it otherwise.
 */
@Component
@Order(10)
public class BootstrapData implements ApplicationRunner {

    /** V001 seeds the platform's own tenant with this fixed id. */
    static final UUID PLATFORM_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final Logger log = LoggerFactory.getLogger(BootstrapData.class);

    private final TenantRepository tenants;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    private final String adminEmail;
    private final String adminPassword;
    private final String adminName;
    private final String demoPassword;

    public BootstrapData(
            TenantRepository tenants,
            UserRepository users,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbc,
            PlatformTransactionManager txManager,
            @Value("${app.bootstrap.admin-email:}") String adminEmail,
            @Value("${app.bootstrap.admin-password:}") String adminPassword,
            @Value("${app.bootstrap.admin-name:}") String adminName,
            @Value("${app.bootstrap.demo-password:}") String demoPassword) {
        this.tenants = tenants;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.adminEmail = adminEmail;
        this.adminPassword = adminPassword;
        this.adminName = adminName;
        this.demoPassword = demoPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        tx.executeWithoutResult(status -> {
            // set_config returns the new value, so this is a query, not an update.
            jdbc.queryForObject("SELECT set_config('app.tenant_id', '*', true)", String.class);
            if (StringUtils.hasText(adminEmail) && StringUtils.hasText(adminPassword)) {
                ensureAdmin();
            }
            if (StringUtils.hasText(demoPassword)) {
                ensureDemoTenant();
            }
        });
    }

    private void ensureAdmin() {
        if (users.findByEmailIgnoreCase(adminEmail.trim()).isPresent()) {
            return;
        }
        User admin = new User();
        admin.setTenantId(PLATFORM_TENANT_ID);
        admin.setName(StringUtils.hasText(adminName) ? adminName.trim() : "Platform Admin");
        admin.setEmail(adminEmail.trim());
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.setRole(UserRole.SUPER_ADMIN);
        admin.setStatus(UserStatus.ACTIVE);
        users.save(admin);
        log.info("Bootstrap: created platform admin {}", admin.getEmail());
    }

    private void ensureDemoTenant() {
        Tenant g1 = ensureTenant("G1 Mobility", "g1-mobility", "g1mobility.in");
        ensureDemoUser(g1.getId(), "Meenakshi Iyer", "meenakshi@g1mobility.in", UserRole.FLEET_ADMIN);
        ensureDemoUser(g1.getId(), "Abhinandan", "abhinandan@g1mobility.in", UserRole.SERVICE_MANAGER);
        ensureDemoUser(g1.getId(), "Dhananjay", "dhananjay@g1mobility.in", UserRole.FLEET_STAFF);
        ensureSisterFleets();
    }

    /**
     * Two more demo fleets beside G1, so the picker, the fleet-by-domain
     * lookup and the multi-tenant screens have more than one tenant to work
     * against. Same gate as G1: only when a demo password is set, and the
     * riders and bikes behind them belong to {@code AdditionalFleetSeeder}.
     */
    private void ensureSisterFleets() {
        ensureSisterFleet("Volt Rides", "volt-rides", "voltrides.in",
                "Kunal Deshmukh", "kunal@voltrides.in",
                "Pooja Patil", "pooja@voltrides.in",
                "Ajay Kulkarni", "ajay@voltrides.in");
        ensureSisterFleet("Gati Mobility", "gati-mobility", "gatimobility.in",
                "Sridhar Reddy", "sridhar@gatimobility.in",
                "Lavanya Rao", "lavanya@gatimobility.in",
                "Vamsi Krishna", "vamsi@gatimobility.in");
    }

    private void ensureSisterFleet(String name, String slug, String domain,
                                   String adminName, String adminEmail,
                                   String staffName, String staffEmail,
                                   String managerName, String managerEmail) {
        Tenant tenant = ensureTenant(name, slug, domain);
        ensureDemoUser(tenant.getId(), adminName, adminEmail, UserRole.FLEET_ADMIN);
        ensureDemoUser(tenant.getId(), staffName, staffEmail, UserRole.FLEET_STAFF);
        ensureDemoUser(tenant.getId(), managerName, managerEmail, UserRole.SERVICE_MANAGER);
    }

    private Tenant ensureTenant(String name, String slug, String domain) {
        return tenants.findBySlugIgnoreCase(slug).orElseGet(() -> {
            Tenant tenant = new Tenant();
            tenant.setName(name);
            tenant.setSlug(slug);
            tenant.setDomain(domain);
            tenant.setStatus("ACTIVE");
            Tenant saved = tenants.save(tenant);
            log.info("Bootstrap: created tenant {}", saved.getSlug());
            return saved;
        });
    }

    private void ensureDemoUser(UUID tenantId, String name, String email, UserRole role) {
        if (users.findByEmailIgnoreCase(email).isPresent()) {
            return;
        }
        User user = new User();
        user.setTenantId(tenantId);
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(demoPassword));
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        users.save(user);
        log.info("Bootstrap: created demo user {}", user.getEmail());
    }
}