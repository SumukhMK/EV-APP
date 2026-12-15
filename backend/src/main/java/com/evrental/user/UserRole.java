package com.evrental.user;

/** Authenticated account roles, mirrored by the frontend user types. */
public enum UserRole {
    SUPER_ADMIN,
    FLEET_ADMIN,
    FLEET_STAFF,
    SERVICE_MANAGER,
    RIDER
}