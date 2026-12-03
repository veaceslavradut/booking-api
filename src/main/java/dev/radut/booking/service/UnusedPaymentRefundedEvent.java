package dev.radut.booking.service;

/**
 * A payment arrived for a booking that could no longer use it and was refunded. Listeners receive
 * it only after the transaction has committed.
 */
public record UnusedPaymentRefundedEvent(long bookingId) {}
