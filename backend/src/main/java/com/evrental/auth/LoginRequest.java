package com.evrental.auth;

import com.evrental.user.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** POST /api/v1/auth/login. */
public record LoginRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Enter a valid email")
        String email,

        @NotBlank(message = "Password is required")
        String password,
        UserRole role,
        AccountType accountType,
        java.util.UUID mobilityId) {
    public enum AccountType { RIDER, STAFF }
}
