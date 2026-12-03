package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.OffsetDateTime;

/**
 * Books a slot returned by {@code GET /api/availability}.
 *
 * @param startAt the slot start with its UTC offset; any offset works, it is compared as an
 *     instant. Past starts are rejected by the service, which uses the application clock
 */
public record CreateBookingRequest(
    @Schema(example = "1") @NotNull @Positive Long serviceId,
    @Schema(example = "1") @NotNull @Positive Long staffId,
    @Schema(example = "2026-12-07T09:00:00+02:00") @NotNull OffsetDateTime startAt) {}
