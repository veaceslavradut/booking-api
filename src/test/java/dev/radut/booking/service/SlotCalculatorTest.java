package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SlotCalculatorTest {

  private static final Duration QUARTER = Duration.ofMinutes(15);
  private static final Instant LONG_AGO = Instant.parse("2000-01-01T00:00:00Z");

  private static Instant at(String time) {
    return Instant.parse("2026-12-07T" + time + ":00Z");
  }

  private static TimeInterval interval(String start, String end) {
    return new TimeInterval(at(start), at(end));
  }

  private static List<Instant> starts(List<TimeInterval> slots) {
    return slots.stream().map(TimeInterval::start).toList();
  }

  @Test
  void shouldOfferEveryStep_whereTheWholeServiceFitsTheWindow() {
    // when
    var slots =
        SlotCalculator.freeSlots(
            interval("09:00", "10:30"), Duration.ofMinutes(45), QUARTER, List.of(), LONG_AGO);

    // then
    assertThat(starts(slots)).containsExactly(at("09:00"), at("09:15"), at("09:30"), at("09:45"));
    assertThat(slots.getLast().end()).isEqualTo(at("10:30"));
  }

  @Test
  void shouldReturnNoSlots_whenServiceIsLongerThanTheWindow() {
    // when
    var slots =
        SlotCalculator.freeSlots(
            interval("09:00", "09:30"), Duration.ofMinutes(45), QUARTER, List.of(), LONG_AGO);

    // then
    assertThat(slots).isEmpty();
  }

  @Test
  void shouldSkipSlotsOverlappingBusyTime_butAllowBackToBackSlots() {
    // given
    var busy = List.of(interval("10:00", "10:30"));

    // when
    var slots =
        SlotCalculator.freeSlots(
            interval("09:00", "11:30"),
            Duration.ofMinutes(30),
            Duration.ofMinutes(30),
            busy,
            LONG_AGO);

    // then
    assertThat(starts(slots)).containsExactly(at("09:00"), at("09:30"), at("10:30"), at("11:00"));
  }

  @Test
  void shouldSkipEverySlotThatTouchesAnyBusyInterval_whenBusyTimesAreUnsorted() {
    // given
    var busy = List.of(interval("11:10", "11:20"), interval("09:20", "09:40"));

    // when
    var slots =
        SlotCalculator.freeSlots(
            interval("09:00", "12:00"),
            Duration.ofMinutes(60),
            Duration.ofMinutes(60),
            busy,
            LONG_AGO);

    // then
    assertThat(starts(slots)).containsExactly(at("10:00"));
  }

  @Test
  void shouldNotOfferSlotsThatAlreadyStarted() {
    // when
    var slots =
        SlotCalculator.freeSlots(
            interval("09:00", "11:00"),
            Duration.ofMinutes(30),
            Duration.ofMinutes(30),
            List.of(),
            at("09:40"));

    // then
    assertThat(starts(slots)).containsExactly(at("10:00"), at("10:30"));
  }

  @Test
  void shouldRejectNonPositiveDurations() {
    var window = interval("09:00", "10:00");

    assertThatThrownBy(
            () -> SlotCalculator.freeSlots(window, Duration.ZERO, QUARTER, List.of(), LONG_AGO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(
            () -> SlotCalculator.freeSlots(window, QUARTER, Duration.ZERO, List.of(), LONG_AGO))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRejectEmptyIntervals() {
    assertThatThrownBy(() -> interval("10:00", "10:00"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
