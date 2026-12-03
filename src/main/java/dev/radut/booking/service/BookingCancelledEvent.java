package dev.radut.booking.service;

/**
 * A booking was cancelled. Listeners receive it only after the transaction has committed.
 *
 * @param wasPaid whether the booking had been paid, and therefore was refunded
 */
public record BookingCancelledEvent(long bookingId, Reason reason, boolean wasPaid) {

  public enum Reason {
    BY_CUSTOMER,
    BY_ADMIN,
    /** Not paid before the hold ran out. */
    HOLD_EXPIRED
  }
}
