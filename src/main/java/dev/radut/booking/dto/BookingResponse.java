package dev.radut.booking.dto;

import dev.radut.booking.domain.BookingStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * A booking as customers, staff and admins see it. Times are in the business time zone.
 *
 * @param price the price fixed when the booking was made
 * @param paymentDeadline until when an unpaid booking holds its slot; {@code null} once paid or
 *     cancelled
 */
public record BookingResponse(
    long id,
    BookingStatus status,
    long serviceId,
    String serviceName,
    long staffId,
    String staffName,
    long customerId,
    String customerName,
    @Schema(example = "2026-12-07T09:00:00+02:00") OffsetDateTime start,
    @Schema(example = "2026-12-07T09:45:00+02:00") OffsetDateTime end,
    @Schema(example = "30.00") BigDecimal price,
    @Schema(example = "eur") String currency,
    Instant paymentDeadline,
    Instant createdAt) {}
