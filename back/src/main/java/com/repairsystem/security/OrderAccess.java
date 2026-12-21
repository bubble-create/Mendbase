package com.repairsystem.security;

import org.springframework.security.core.Authentication;

public final class OrderAccess {
    private OrderAccess() {}

    public static boolean isSuperAdmin(Authentication user) {
        return user != null && user.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_SUPER_ADMIN".equals(authority.getAuthority()));
    }

    public static long adminId(Authentication user) {
        return Long.parseLong(user.getName());
    }

    public static Long visibilityOwner(Authentication user) {
        return isSuperAdmin(user) ? null : adminId(user);
    }
}
