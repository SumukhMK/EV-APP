package com.evrental.rider;

import com.evrental.auth.JwtPrincipal;
import com.evrental.common.ConflictException;
import com.evrental.common.ValidationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * A rider's sign-in for the rider app: created once, then reset by an admin
 * when the rider forgets the password or changes email.
 */
@RestController
@RequestMapping("/api/v1/riders")
public class RiderLoginController {
    private final RiderService riders;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    public RiderLoginController(RiderService riders, JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.riders = riders;
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    record Credentials(@NotBlank @Email @Size(max = 160) String email,
                       @NotBlank @Size(min = 8, max = 72) String password) {}

    record LoginAccount(String email) {}

    @PostMapping("/{riderCode}/login")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void create(@PathVariable String riderCode, @Valid @RequestBody Credentials credentials) {
        var rider = riders.findByRiderCode(riderCode);
        if (rider.hasLoginAccount()) throw new ConflictException("This rider already has a login");
        requireBcryptLength(credentials.password());

        UUID account = jdbc.query("""
                INSERT INTO users (tenant_id, name, email, password_hash, role, status)
                VALUES (?, ?, ?, ?, 'RIDER', 'ACTIVE') ON CONFLICT DO NOTHING RETURNING id
                """, (rs, i) -> rs.getObject(1, UUID.class), rider.getTenantId(), rider.getName(),
                credentials.email().trim(), encoder.encode(credentials.password())).stream().findFirst()
                .orElseThrow(() -> new ConflictException("This email is already in use", "email"));

        // A competing setup rolls back its new user along with the failed link.
        if (jdbc.update("UPDATE riders SET login_user_id = ? WHERE id = ? AND login_user_id IS NULL",
                account, rider.getId()) != 1) throw new ConflictException("This rider already has a login");
    }

    /** The email the rider signs in with, so a reset starts from the current value. */
    @GetMapping("/{riderCode}/login")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
    @Transactional(readOnly = true)
    public LoginAccount account(@PathVariable String riderCode) {
        var rider = riders.findByRiderCode(riderCode);
        if (!rider.hasLoginAccount()) throw new ConflictException("This rider has no login yet");
        return new LoginAccount(currentEmail(rider.getLoginUserId()));
    }

    /**
     * Replaces the rider's sign-in email and password and signs the rider out
     * everywhere. Revoking every live refresh token is what makes this a reset
     * rather than a second password: a phone holding the old session cannot
     * renew it, so it ends once its short-lived access token expires.
     */
    @PutMapping("/{riderCode}/login")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void reset(@PathVariable String riderCode, @Valid @RequestBody Credentials credentials,
                      Authentication authentication) {
        var rider = riders.findByRiderCode(riderCode);
        if (!rider.hasLoginAccount()) throw new ConflictException("This rider has no login yet. Set one up first.");
        requireBcryptLength(credentials.password());
        UUID account = rider.getLoginUserId();
        String fromEmail = currentEmail(account);
        String toEmail = credentials.email().trim();

        int updated;
        try {
            updated = jdbc.update("""
                    UPDATE users SET email = ?, password_hash = ?, updated_on = now()
                    WHERE id = ? AND role = 'RIDER'
                    """, toEmail, encoder.encode(credentials.password()), account);
        } catch (DuplicateKeyException e) {
            // Email is unique across every fleet; another fleet's account is
            // invisible here under RLS, so the index is the check that sees it.
            throw new ConflictException("This email is already in use", "email");
        }
        if (updated != 1) throw new ConflictException("This rider's login could not be found. Reload and try again.");

        jdbc.update("UPDATE refresh_tokens SET revoked_at = now() WHERE user_id = ? AND revoked_at IS NULL", account);
        JwtPrincipal actor = (JwtPrincipal) authentication.getPrincipal();
        jdbc.update("""
                INSERT INTO rider_login_resets (tenant_id, rider_id, from_email, to_email, actor_name)
                VALUES (?, ?, ?, ?, ?)
                """, rider.getTenantId(), rider.getId(), fromEmail, toEmail, actorName(actor.userId()));
    }

    private String currentEmail(UUID account) {
        return jdbc.queryForList("SELECT email FROM users WHERE id = ?", String.class, account).stream().findFirst()
                .orElseThrow(() -> new ConflictException("This rider's login could not be found. Reload and try again."));
    }

    private String actorName(UUID userId) {
        return jdbc.queryForList("SELECT name FROM users WHERE id = ?", String.class, userId).stream()
                .findFirst().orElse("Unknown");
    }

    private static void requireBcryptLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ValidationException("password", "Use a password of at most 72 UTF-8 bytes");
    }
}
