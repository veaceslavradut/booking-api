package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** Working interval for one day of the week, in the business's local time. */
public record WorkingHoursRequest(
    @Schema(example = "MONDAY") @NotNull DayOfWeek dayOfWeek,
    @Schema(type = "string", example = "09:00") @NotNull LocalTime startTime,
    @Schema(type = "string", example = "17:00") @NotNull LocalTime endTime) {

  @Schema(hidden = true)
  @AssertTrue(message = "startTime must be before endTime") public boolean isStartBeforeEnd() {
    return startTime == null || endTime == null || startTime.isBefore(endTime);
  }
}
