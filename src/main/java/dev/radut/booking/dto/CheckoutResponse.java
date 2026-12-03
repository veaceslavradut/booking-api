package dev.radut.booking.dto;

import dev.radut.booking.domain.PaymentProvider;
import dev.radut.booking.domain.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A checkout attempt.
 *
 * @param checkoutUrl with Stripe, the hosted payment page to send the customer to; with the fake
 *     provider, an endpoint to {@code POST} to as the customer to simulate the payment
 * @param expiresAt after this moment the checkout page no longer accepts a payment
 */
public record CheckoutResponse(
    long paymentId,
    long bookingId,
    PaymentProvider provider,
    PaymentStatus status,
    @Schema(example = "30.00") BigDecimal amount,
    @Schema(example = "eur") String currency,
    String checkoutUrl,
    Instant expiresAt) {}
