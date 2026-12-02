package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Free slots for one service with one staff member on one day.
 *
 * @param date a day of the business calendar
 * @param businessTimeZone the zone the business works in; {@code date} belongs to it
 * @param timeZone the zone the slot times are expressed in: the caller's, if they asked for one
 */
public record AvailabilityResponse(
    long serviceId,
    long staffId,
    LocalDate date,
    @Schema(example = "Europe/Chisinau") String businessTimeZone,
    @Schema(example = "Europe/Chisinau") String timeZone,
    int durationMinutes,
    List<Slot> slots) {

  public record Slot(
      @Schema(example = "2026-12-07T09:00:00+02:00") OffsetDateTime start,
      @Schema(example = "2026-12-07T09:45:00+02:00") OffsetDateTime end) {}
}
