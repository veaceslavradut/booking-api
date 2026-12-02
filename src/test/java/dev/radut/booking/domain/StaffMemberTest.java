package dev.radut.booking.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.radut.booking.domain.StaffMember.TimeRange;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StaffMemberTest {

  private final StaffMember staff =
      new StaffMember(new User("anna@example.com", "{bcrypt}hash", "Anna", Role.STAFF));

  private static TimeRange range(String start, String end) {
    return new TimeRange(LocalTime.parse(start), LocalTime.parse(end));
  }

  private static Map<DayOfWeek, TimeRange> schedule(Object... dayAndRange) {
    Map<DayOfWeek, TimeRange> schedule = new EnumMap<>(DayOfWeek.class);
    for (int i = 0; i < dayAndRange.length; i += 2) {
      schedule.put((DayOfWeek) dayAndRange[i], (TimeRange) dayAndRange[i + 1]);
    }
    return schedule;
  }

  @Test
  void shouldUpdateExistingDaysInPlace_removeMissingDays_andAddNewOnes() {
    // given
    staff.replaceWorkingHours(
        schedule(
            DayOfWeek.MONDAY, range("09:00", "17:00"),
            DayOfWeek.TUESDAY, range("09:00", "17:00")));
    WorkingHours originalMonday = staff.getWorkingHours().getFirst();

    // when
    staff.replaceWorkingHours(
        schedule(
            DayOfWeek.MONDAY, range("10:00", "14:00"),
            DayOfWeek.FRIDAY, range("12:00", "20:00")));

    // then
    assertThat(staff.getWorkingHours())
        .extracting(WorkingHours::getDayOfWeek)
        .containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    assertThat(staff.getWorkingHours()).contains(originalMonday);
    assertThat(originalMonday.getStartTime()).isEqualTo(LocalTime.of(10, 0));
    assertThat(originalMonday.getEndTime()).isEqualTo(LocalTime.of(14, 0));
  }

  @Test
  void shouldClearSchedule_whenNoDaysAreGiven() {
    // given
    staff.replaceWorkingHours(schedule(DayOfWeek.MONDAY, range("09:00", "17:00")));

    // when
    staff.replaceWorkingHours(Map.of());

    // then
    assertThat(staff.getWorkingHours()).isEmpty();
  }

  @Test
  void shouldRejectRangeThatDoesNotEndAfterItStarts() {
    assertThatThrownBy(
            () -> staff.replaceWorkingHours(schedule(DayOfWeek.MONDAY, range("17:00", "17:00"))))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
