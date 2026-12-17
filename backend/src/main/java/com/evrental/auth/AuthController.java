package com.evrental.auth;

import com.evrental.platform.TenantRepository.MobilityOption;
import com.evrental.user.UserResponse;
import java.util.List;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The four S0 auth endpoints. Login, refresh and logout are open (SecurityConfig
 * permits them); /me requires a valid access token.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.email(), request.password(), request.role(), request.accountType(), request.mobilityId());
    }

    public record MobilityPage(List<MobilityOption> content, boolean last) {}

    @GetMapping("/mobilities")
    public MobilityPage mobilities(
            @RequestParam(defaultValue = "0") int page) {
        var slice = authService.mobilities(page);
        return new MobilityPage(slice.getContent(), slice.isLast());
    }

    @PostMapping("/mobilities")
    public AuthService.StaffMobility resolveStaffMobility(@Valid @RequestBody LoginRequest request) {
        return authService.resolveStaffMobility(request.email(), request.password());
    }

    /** Public: resolves a fleet from an email domain for the login page. 404 when unknown. */
    @GetMapping("/fleet")
    public ResponseEntity<AuthService.StaffMobility> fleetByDomain(@RequestParam String domain) {
        AuthService.StaffMobility fleet = authService.fleetByDomain(domain);
        return fleet == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(fleet);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestBody(required = false) LogoutRequest request) {
        authService.logout(request == null ? null : request.refreshToken());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public UserResponse me(Authentication authentication) {
        JwtPrincipal principal = (JwtPrincipal) authentication.getPrincipal();
        return authService.me(principal.userId());
    }
}
