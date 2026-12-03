package dev.radut.booking.service;

/** A booking was paid. Listeners receive it only after the transaction has committed. */
public record BookingConfirmedEvent(long bookingId) {}
