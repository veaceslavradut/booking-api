package dev.radut.booking.dto;

import dev.radut.booking.domain.Role;
import java.time.Instant;

/** Public view of a user account; never contains the password hash. */
public record UserResponse(Long id, String email, String fullName, Role role, Instant createdAt) {}
