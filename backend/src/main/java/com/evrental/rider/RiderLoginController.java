package com.evrental.rider;

import com.evrental.common.ConflictException;
import com.evrental.common.ValidationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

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

    @PostMapping("/{riderCode}/login")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','FLEET_ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void create(@PathVariable String riderCode, @Valid @RequestBody Credentials credentials) {
        var rider = riders.findByRiderCode(riderCode);
        if (rider.hasLoginAccount()) throw new ConflictException("This rider already has a login");
        if (credentials.password().getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ValidationException("password", "Use a password of at most 72 UTF-8 bytes");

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
}
