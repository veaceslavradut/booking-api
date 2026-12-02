package dev.radut.booking.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Splits a working window into bookable slots. It works on instants rather than local times, so a
 * daylight saving change inside the window cannot produce a slot that is an hour too long or short.
 */
final class SlotCalculator {

  private SlotCalculator() {}

  /**
   * @param window when the staff member works that day
   * @param duration how long the service takes
   * @param step the distance between candidate start times, counted from the window start
   * @param busy intervals that are already taken, in any order
   * @param notBefore the earliest allowed start, usually "now", so past slots are not offered
   * @return the free slots in chronological order; each one fits the window completely
   */
  static List<TimeInterval> freeSlots(
      TimeInterval window,
      Duration duration,
      Duration step,
      Collection<TimeInterval> busy,
      Instant notBefore) {
    if (!duration.isPositive() || !step.isPositive()) {
      throw new IllegalArgumentException("duration and step must be positive");
    }
    List<TimeInterval> slots = new ArrayList<>();
    for (Instant start = window.start();
        !start.plus(duration).isAfter(window.end());
        start = start.plus(step)) {
      if (start.isBefore(notBefore)) {
        continue;
      }
      var slot = new TimeInterval(start, start.plus(duration));
      if (busy.stream().noneMatch(slot::overlaps)) {
        slots.add(slot);
      }
    }
    return slots;
  }
}
