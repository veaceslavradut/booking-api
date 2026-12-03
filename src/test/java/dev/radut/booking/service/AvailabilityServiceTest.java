package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.StaffMember.TimeRange;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.AvailabilityResponse;
import dev.radut.booking.dto.AvailabilityResponse.Slot;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.repository.BookingRepository;
import dev.radut.booking.repository.ServiceOfferingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AvailabilityServiceTest {

  private static final ZoneId CHISINAU = ZoneId.of("Europe/Chisinau");
  private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
  private static final long HAIRCUT_ID = 1L;
  private static final long ANNA_ID = 5L;

  @Mock private ServiceOfferingRepository serviceRepository;
  @Mock private StaffMemberRepository staffRepository;
  @Mock private BookingRepository bookingRepository;

  private ServiceOffering haircut;
  private StaffMember anna;

  @BeforeEach
  void setUp() {
    haircut = service(HAIRCUT_ID, "Haircut", 45);
    anna = new StaffMember(new User("anna@example.com", "{bcrypt}hash", "Anna", Role.STAFF));
    anna.replaceServices(List.of(haircut));
    anna.replaceWorkingHours(Map.of(DayOfWeek.MONDAY, range("09:00", "11:00")));
    ReflectionTestUtils.setField(anna, "id", ANNA_ID);
  }

  private static ServiceOffering service(long id, String name, int minutes) {
    var service = new ServiceOffering(name, null, minutes, new BigDecimal("30.00"));
    ReflectionTestUtils.setField(service, "id", id);
    return service;
  }

  private static TimeRange range(String start, String end) {
    return new TimeRange(LocalTime.parse(start), LocalTime.parse(end));
  }

  private AvailabilityService serviceAt(String now) {
    return new AvailabilityService(
        serviceRepository,
        staffRepository,
        bookingRepository,
        new BusinessProperties(CHISINAU, Duration.ofMinutes(15), Period.ofDays(90)),
        Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
  }

  private AvailabilityService service() {
    return serviceAt("2026-12-01T00:00:00Z");
  }

  private void givenHaircutWithAnna() {
    when(serviceRepository.findById(HAIRCUT_ID)).thenReturn(Optional.of(haircut));
    when(staffRepository.findWithScheduleById(ANNA_ID)).thenReturn(Optional.of(anna));
  }

  private static List<String> starts(AvailabilityResponse response) {
    return response.slots().stream().map(Slot::start).map(OffsetDateTime::toString).toList();
  }

  @Test
  void shouldOfferSlotsInsideWorkingHours_inBusinessTimeZoneByDefault() {
    // given
    givenHaircutWithAnna();

    // when
    var response = service().findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY, null);

    // then
    assertThat(starts(response))
        .containsExactly(
            "2026-12-07T09:00+02:00",
            "2026-12-07T09:15+02:00",
            "2026-12-07T09:30+02:00",
            "2026-12-07T09:45+02:00",
            "2026-12-07T10:00+02:00",
            "2026-12-07T10:15+02:00");
    assertThat(response.slots().getLast().end()).hasToString("2026-12-07T11:00+02:00");
    assertThat(response.timeZone()).isEqualTo("Europe/Chisinau");
    assertThat(response.businessTimeZone()).isEqualTo("Europe/Chisinau");
    assertThat(response.durationMinutes()).isEqualTo(45);
  }

  @Test
  void shouldLeaveOutSlotsOverlappingLiveBookings() {
    // given: a booking 09:30-10:15 local, i.e. 07:30-08:15 UTC
    givenHaircutWithAnna();
    var customer = new User("c@example.com", "{bcrypt}hash", "Cora", Role.CUSTOMER);
    var booking =
        new Booking(
            customer,
            anna,
            haircut,
            Instant.parse("2026-12-07T07:30:00Z"),
            Instant.parse("2026-12-07T08:15:00Z"),
            new BigDecimal("30.00"),
            "eur",
            Instant.parse("2026-12-01T00:15:00Z"));
    when(bookingRepository.findLiveForStaffBetween(
            ANNA_ID, Instant.parse("2026-12-07T07:00:00Z"), Instant.parse("2026-12-07T09:00:00Z")))
        .thenReturn(List.of(booking));

    // when
    var response = service().findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY, null);

    // then: only 10:15-11:00 is left; 09:00-09:45 would overlap the booking at 09:30
    assertThat(starts(response)).containsExactly("2026-12-07T10:15+02:00");
  }

  @Test
  void shouldExpressSlotsInCallersTimeZone_whenOneIsGiven() {
    // given
    givenHaircutWithAnna();

    // when
    var response = service().findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY, "America/New_York");

    // then: 09:00 in Chisinau (UTC+2) is 02:00 in New York (UTC-5), the same instant
    assertThat(starts(response)).first().isEqualTo("2026-12-07T02:00-05:00");
    assertThat(response.slots().getFirst().start().toInstant())
        .isEqualTo(Instant.parse("2026-12-07T07:00:00Z"));
    assertThat(response.timeZone()).isEqualTo("America/New_York");
    assertThat(response.businessTimeZone()).isEqualTo("Europe/Chisinau");
  }

  @Test
  void shouldRejectUnknownTimeZone() {
    assertThatThrownBy(() -> service().findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY, "Mars/Olympus"))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessage("Unknown time zone; use an IANA id such as Europe/Chisinau");
  }

  @Test
  void shouldReturnNoSlots_onStaffDayOff() {
    // given
    givenHaircutWithAnna();

    // when
    var response = service().findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY.plusDays(1), null);

    // then
    assertThat(response.slots()).isEmpty();
  }

  @Test
  void shouldLeaveOutSlotsThatAlreadyStarted_whenDateIsToday() {
    // given: 10:05 in Chisinau
    givenHaircutWithAnna();

    // when
    var response =
        serviceAt("2026-12-07T08:05:00Z").findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY, null);

    // then
    assertThat(starts(response)).containsExactly("2026-12-07T10:15+02:00");
  }

  @Test
  void shouldKeepRealDurations_whenClocksGoForwardDuringWorkingHours() {
    // given: on 2027-03-28 Chisinau skips from 03:00 to 04:00, so 01:00-05:00 is only 3 hours
    givenNightShift("01:00", "05:00", 60);

    // when
    var response =
        nightService("2027-03-01T00:00:00Z")
            .findFreeSlots(2L, ANNA_ID, LocalDate.of(2027, 3, 28), null);

    // then
    assertThat(response.slots()).hasSize(3);
    assertThat(response.slots())
        .allSatisfy(
            slot ->
                assertThat(Duration.between(slot.start(), slot.end()))
                    .isEqualTo(Duration.ofHours(1)));
    assertThat(response.slots().getFirst().start()).hasToString("2027-03-28T01:00+02:00");
    assertThat(response.slots().getLast().end()).hasToString("2027-03-28T05:00+03:00");
  }

  @Test
  void shouldRejectService_thatStaffMemberDoesNotProvide() {
    // given
    var beardTrim = service(3L, "Beard trim", 20);
    when(serviceRepository.findById(3L)).thenReturn(Optional.of(beardTrim));
    when(staffRepository.findWithScheduleById(ANNA_ID)).thenReturn(Optional.of(anna));

    // when / then
    assertThatThrownBy(() -> service().findFreeSlots(3L, ANNA_ID, MONDAY, null))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessage("Staff member 5 does not provide service 3");
  }

  @Test
  void shouldTreatInactiveServiceAsMissing() {
    // given
    haircut.deactivate();
    when(serviceRepository.findById(HAIRCUT_ID)).thenReturn(Optional.of(haircut));

    // when / then
    assertThatThrownBy(() -> service().findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY, null))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void shouldTreatInactiveStaffAsMissing() {
    // given
    anna.deactivate();
    givenHaircutWithAnna();

    // when / then
    assertThatThrownBy(() -> service().findFreeSlots(HAIRCUT_ID, ANNA_ID, MONDAY, null))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  private AvailabilityService nightService(String now) {
    return new AvailabilityService(
        serviceRepository,
        staffRepository,
        bookingRepository,
        new BusinessProperties(CHISINAU, Duration.ofHours(1), Period.ofDays(90)),
        Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
  }

  private void givenNightShift(String start, String end, int minutes) {
    var nightShift = service(2L, "Night shift", minutes);
    anna.replaceServices(List.of(nightShift));
    anna.replaceWorkingHours(Map.of(DayOfWeek.SUNDAY, range(start, end)));
    when(serviceRepository.findById(2L)).thenReturn(Optional.of(nightShift));
    when(staffRepository.findWithScheduleById(ANNA_ID)).thenReturn(Optional.of(anna));
  }

  @Test
  void shouldKeepRealDurations_whenClocksGoBackDuringWorkingHours() {
    // given: on 2026-10-25 Chisinau repeats 03:00-04:00, so 01:00-05:00 lasts 5 hours
    givenNightShift("01:00", "05:00", 60);

    // when
    var response =
        nightService("2026-10-01T00:00:00Z")
            .findFreeSlots(2L, ANNA_ID, LocalDate.of(2026, 10, 25), null);

    // then
    assertThat(response.slots()).hasSize(5);
    assertThat(response.slots().getFirst().start()).hasToString("2026-10-25T01:00+03:00");
    assertThat(response.slots().getLast().end()).hasToString("2026-10-25T05:00+02:00");
  }

  @Test
  void shouldReturnNoSlots_whenShiftVanishesInDaylightSavingGap() {
    // given: 03:30 does not exist on 2027-03-28 and becomes 04:30, after the 04:15 end
    givenNightShift("03:30", "04:15", 15);

    // when
    var response =
        nightService("2027-03-01T00:00:00Z")
            .findFreeSlots(2L, ANNA_ID, LocalDate.of(2027, 3, 28), null);

    // then
    assertThat(response.slots()).isEmpty();
  }

  @Test
  void shouldRejectDates_inThePastOrBeyondTheBookingHorizon() {
    // given: today is 2026-12-01 in Chisinau and the horizon is 90 days
    var service = service();

    // when / then
    assertThatThrownBy(
            () -> service.findFreeSlots(HAIRCUT_ID, ANNA_ID, LocalDate.of(2026, 11, 30), null))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessage("date must be between 2026-12-01 and 2027-03-01 (business calendar)");
    assertThatThrownBy(
            () -> service.findFreeSlots(HAIRCUT_ID, ANNA_ID, LocalDate.of(2027, 3, 2), null))
        .isInstanceOf(InvalidRequestException.class);
  }
}
