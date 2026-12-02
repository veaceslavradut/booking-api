package dev.radut.booking.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The full weekly schedule of a staff member. Days that are left out become days off. */
public record WeeklyScheduleRequest(
    @NotNull @Size(max = 7) List<@NotNull @Valid WorkingHoursRequest> days) {}
