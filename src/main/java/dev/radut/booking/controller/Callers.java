package dev.radut.booking.controller;

import org.springframework.security.core.Authentication;

/** Small helpers for endpoints that answer differently depending on who is asking. */
final class Callers {

  private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";

  private Callers() {}

  /** Whether the caller is an admin; {@code false} for anonymous callers on public endpoints. */
  static boolean isAdmin(Authentication authentication) {
    return authentication != null
        && authentication.getAuthorities().stream()
            .anyMatch(authority -> ADMIN_AUTHORITY.equals(authority.getAuthority()));
  }

  /** The user id, which is the subject of the JWT (see {@code TokenService}). */
  static long userId(Authentication authentication) {
    return Long.parseLong(authentication.getName());
  }
}
