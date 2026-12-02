package dev.radut.booking.dto;

import java.util.List;

/**
 * Public view of a staff member. Account details (id, email) stay private; admins see them under
 * /api/users.
 */
public record StaffResponse(
    Long id,
    String fullName,
    boolean active,
    List<ServiceSummary> services,
    List<WorkingHoursResponse> workingHours) {

  public record ServiceSummary(Long id, String name, int durationMinutes) {}
}
