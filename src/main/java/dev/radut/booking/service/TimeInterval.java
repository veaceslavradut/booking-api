package dev.radut.booking.service;

import java.time.Instant;

/** A half-open interval {@code [start, end)} on the timeline; the end belongs to the next one. */
record TimeInterval(Instant start, Instant end) {

  TimeInterval {
    if (!start.isBefore(end)) {
      throw new IllegalArgumentException("start must be before end");
    }
  }

  /** Back-to-back intervals (one ends exactly when the other starts) do not overlap. */
  boolean overlaps(TimeInterval other) {
    return start.isBefore(other.end) && other.start.isBefore(end);
  }
}
