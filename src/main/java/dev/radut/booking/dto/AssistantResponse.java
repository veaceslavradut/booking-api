package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * How the request was understood and the matching free slots. Each suggestion has everything needed
 * for {@code POST /api/bookings}.
 *
 * @param interpretedBy {@code ai} or {@code rules}: which parser read the request
 * @param message a short explanation for the customer, e.g. what is missing
 */
public record AssistantResponse(
    @Schema(example = "ai") String interpretedBy,
    Interpretation interpretation,
    String message,
    List<Suggestion> suggestions) {

  /**
   * The request as matched against the catalog; {@code null} fields were not specified or not
   * found.
   *
   * @param earliest start no earlier than this, business time zone
   * @param latest end no later than this, business time zone
   */
  public record Interpretation(
      Long serviceId,
      String serviceName,
      Long staffId,
      String staffName,
      LocalDate date,
      @Schema(type = "string", example = "18:00") LocalTime earliest,
      @Schema(type = "string", example = "20:00") LocalTime latest) {}

  public record Suggestion(
      long serviceId,
      long staffId,
      String staffName,
      @Schema(example = "2026-12-11T18:00:00+02:00") OffsetDateTime start,
      @Schema(example = "2026-12-11T18:45:00+02:00") OffsetDateTime end) {}
}
