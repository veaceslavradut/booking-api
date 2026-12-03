package dev.radut.booking.domain;

/** Lifecycle of a booking. Every status except {@link #CANCELLED} keeps the slot taken. */
public enum BookingStatus {
  /** Created, the slot is held until the customer pays. */
  PENDING_PAYMENT,
  CONFIRMED,
  CANCELLED,
  COMPLETED
}
