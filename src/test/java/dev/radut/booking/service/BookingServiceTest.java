package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.config.PaymentProperties;
import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.BookingStatus;
import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.CreateBookingRequest;
import dev.radut.booking.exception.ConflictException;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.mapper.BookingMapper;
import dev.radut.booking.repository.BookingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import dev.radut.booking.repository.UserRepository;
import dev.radut.booking.service.AvailabilityService.DayPlan;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

  private static final ZoneId CHISINAU = ZoneId.of("Europe/Chisinau");
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
  private static final Instant NINE = Instant.parse("2026-12-07T07:00:00Z");
  private static final Instant NINE_FORTY_FIVE = Instant.parse("2026-12-07T07:45:00Z");
  private static final long CUSTOMER_ID = 10L;
  private static final long OTHER_CUSTOMER_ID = 11L;
  private static final long STAFF_USER_ID = 20L;
  private static final PaymentProperties PAYMENTS =
      new PaymentProperties(
          "eur",
          Duration.ofMinutes(15),
          Duration.ofMinutes(1),
          "http://localhost:8080",
          true,
          new PaymentProperties.Stripe(null, null));

  @Mock private BookingRepository bookingRepository;
  @Mock private StaffMemberRepository staffRepository;
  @Mock private UserRepository userRepository;
  @Mock private AvailabilityService availabilityService;
  @Mock private PaymentService paymentService;
  @Mock private ApplicationEventPublisher events;

  private BookingService bookingService;
  private User customer;
  private StaffMember anna;
  private ServiceOffering haircut;

  @BeforeEach
  void setUp() {
    var business = new BusinessProperties(CHISINAU, Duration.ofMinutes(15), Period.ofDays(90));
    bookingService =
        new BookingService(
            bookingRepository,
            staffRepository,
            userRepository,
            availabilityService,
            new BookingMapper(business),
            paymentService,
            business,
            PAYMENTS,
            Clock.fixed(NOW, ZoneOffset.UTC),
            events,
            mock(PlatformTransactionManager.class));

    customer = user(CUSTOMER_ID, "cora@example.com", "Cora", Role.CUSTOMER);
    anna = new StaffMember(user(STAFF_USER_ID, "anna@example.com", "Anna", Role.STAFF));
    ReflectionTestUtils.setField(anna, "id", 5L);
    haircut = new ServiceOffering("Haircut", null, 45, new BigDecimal("30.00"));
    ReflectionTestUtils.setField(haircut, "id", 1L);
  }

  private static User user(long id, String email, String name, Role role) {
    var user = new User(email, "{bcrypt}hash", name, role);
    ReflectionTestUtils.setField(user, "id", id);
    return user;
  }

  private static CreateBookingRequest request(Instant start) {
    return new CreateBookingRequest(1L, 5L, OffsetDateTime.ofInstant(start, CHISINAU));
  }

  private void givenDay(List<TimeInterval> candidates, List<TimeInterval> free) {
    when(availabilityService.businessDate(NINE)).thenReturn(MONDAY);
    when(availabilityService.planDay(1L, 5L, MONDAY))
        .thenReturn(new DayPlan(haircut, anna, candidates, free));
  }

  private Booking booking(Instant start) {
    var booking =
        new Booking(
            customer,
            anna,
            haircut,
            start,
            start.plus(Duration.ofMinutes(45)),
            BigDecimal.TEN,
            "eur",
            NOW.plus(Duration.ofMinutes(15)));
    ReflectionTestUtils.setField(booking, "id", 100L);
    return booking;
  }

  @Test
  void shouldCreatePendingBooking_withPriceCopiedFromService() {
    // given
    var slot = new TimeInterval(NINE, NINE_FORTY_FIVE);
    givenDay(List.of(slot), List.of(slot));
    when(userRepository.getReferenceById(CUSTOMER_ID)).thenReturn(customer);
    when(bookingRepository.saveAndFlush(any(Booking.class)))
        .thenAnswer(
            call -> {
              Booking saved = call.getArgument(0);
              ReflectionTestUtils.setField(saved, "id", 100L);
              return saved;
            });

    // when
    var response = bookingService.create(CUSTOMER_ID, request(NINE));

    // then
    assertThat(response.status()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    assertThat(response.price()).isEqualByComparingTo("30.00");
    assertThat(response.start()).hasToString("2026-12-07T09:00+02:00");
    assertThat(response.end()).hasToString("2026-12-07T09:45+02:00");
    assertThat(response.customerName()).isEqualTo("Cora");
    assertThat(response.staffName()).isEqualTo("Anna");
    assertThat(response.currency()).isEqualTo("eur");
    assertThat(response.paymentDeadline()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
  }

  @Test
  void shouldRejectStartThatIsNotOfferedSlot() {
    // given: 09:07 is not on the 15-minute grid
    Instant offGrid = NINE.plus(Duration.ofMinutes(7));
    when(availabilityService.businessDate(offGrid)).thenReturn(MONDAY);
    var slot = new TimeInterval(NINE, NINE_FORTY_FIVE);
    when(availabilityService.planDay(1L, 5L, MONDAY))
        .thenReturn(new DayPlan(haircut, anna, List.of(slot), List.of(slot)));

    // when / then
    assertThatThrownBy(() -> bookingService.create(CUSTOMER_ID, request(offGrid)))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessageStartingWith("startAt is not a bookable start time");
    verify(bookingRepository, never()).saveAndFlush(any());
  }

  @Test
  void shouldReturnConflict_whenSlotIsAlreadyTaken() {
    // given
    givenDay(List.of(new TimeInterval(NINE, NINE_FORTY_FIVE)), List.of());

    // when / then
    assertThatThrownBy(() -> bookingService.create(CUSTOMER_ID, request(NINE)))
        .isInstanceOf(ConflictException.class);
    verify(bookingRepository, never()).saveAndFlush(any());
  }

  @Test
  void shouldReturnConflict_whenConcurrentBookingWinsTheRace() {
    // given: the check passed, but the exclusion constraint rejects the insert
    var slot = new TimeInterval(NINE, NINE_FORTY_FIVE);
    givenDay(List.of(slot), List.of(slot));
    when(userRepository.getReferenceById(CUSTOMER_ID)).thenReturn(customer);
    when(bookingRepository.saveAndFlush(any(Booking.class)))
        .thenThrow(
            new DataIntegrityViolationException(
                "insert failed",
                new SQLException(
                    "ERROR: conflicting key value violates exclusion constraint"
                        + " \"ex_bookings_staff_overlap\"",
                    "23P01")));

    // when / then
    assertThatThrownBy(() -> bookingService.create(CUSTOMER_ID, request(NINE)))
        .isInstanceOf(ConflictException.class)
        .hasMessageContaining("just been booked");
  }

  @Test
  void shouldRethrowOtherIntegrityViolations() {
    // given
    var slot = new TimeInterval(NINE, NINE_FORTY_FIVE);
    givenDay(List.of(slot), List.of(slot));
    when(userRepository.getReferenceById(CUSTOMER_ID)).thenReturn(customer);
    var failure =
        new DataIntegrityViolationException(
            "insert failed", new SQLException("violates foreign key \"fk_bookings_customer\""));
    when(bookingRepository.saveAndFlush(any(Booking.class))).thenThrow(failure);

    // when / then
    assertThatThrownBy(() -> bookingService.create(CUSTOMER_ID, request(NINE))).isSameAs(failure);
  }

  @Test
  void shouldCancelOwnBooking() {
    // given
    Booking booking = booking(NINE);
    when(bookingRepository.findWithDetailsById(100L)).thenReturn(Optional.of(booking));

    // when
    var response = bookingService.cancel(100L, CUSTOMER_ID, false);

    // then
    assertThat(response.status()).isEqualTo(BookingStatus.CANCELLED);
    assertThat(booking.getCancelledAt()).isEqualTo(NOW);
    verify(events)
        .publishEvent(
            new BookingCancelledEvent(100L, BookingCancelledEvent.Reason.BY_CUSTOMER, false));
  }

  @Test
  void shouldHideOtherCustomersBooking_whenCancelling() {
    // given
    when(bookingRepository.findWithDetailsById(100L)).thenReturn(Optional.of(booking(NINE)));

    // when / then
    assertThatThrownBy(() -> bookingService.cancel(100L, OTHER_CUSTOMER_ID, false))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void shouldLetAdminCancelAnyBooking() {
    // given
    when(bookingRepository.findWithDetailsById(100L)).thenReturn(Optional.of(booking(NINE)));

    // when
    var response = bookingService.cancel(100L, 1L, true);

    // then
    assertThat(response.status()).isEqualTo(BookingStatus.CANCELLED);
    verify(events)
        .publishEvent(
            new BookingCancelledEvent(100L, BookingCancelledEvent.Reason.BY_ADMIN, false));
  }

  @Test
  void shouldReturnConflict_whenBookingIsAlreadyCancelled() {
    // given
    Booking booking = booking(NINE);
    booking.cancel(NOW);
    when(bookingRepository.findWithDetailsById(100L)).thenReturn(Optional.of(booking));

    // when / then
    assertThatThrownBy(() -> bookingService.cancel(100L, CUSTOMER_ID, false))
        .isInstanceOf(ConflictException.class)
        .hasMessage("A CANCELLED booking cannot be cancelled");
  }

  @Test
  void shouldReturnConflict_whenBookingAlreadyStarted() {
    // given
    when(bookingRepository.findWithDetailsById(100L))
        .thenReturn(Optional.of(booking(NOW.minus(Duration.ofMinutes(10)))));

    // when / then
    assertThatThrownBy(() -> bookingService.cancel(100L, CUSTOMER_ID, false))
        .isInstanceOf(ConflictException.class)
        .hasMessageContaining("already started");
  }

  @Test
  void shouldShowBooking_toItsStaffMemberButNotToOthers() {
    // given
    when(bookingRepository.findWithDetailsById(100L)).thenReturn(Optional.of(booking(NINE)));

    // when / then
    assertThat(bookingService.get(100L, STAFF_USER_ID, false).id()).isEqualTo(100L);
    assertThatThrownBy(() -> bookingService.get(100L, OTHER_CUSTOMER_ID, false))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void shouldReturnStaffScheduleForWholeBusinessDays() {
    // given
    when(staffRepository.findByUserId(STAFF_USER_ID)).thenReturn(Optional.of(anna));
    when(bookingRepository.findScheduleForStaffBetween(
            5L, Instant.parse("2026-12-06T22:00:00Z"), Instant.parse("2026-12-08T22:00:00Z")))
        .thenReturn(List.of(booking(NINE)));

    // when
    var schedule = bookingService.scheduleForStaffUser(STAFF_USER_ID, MONDAY, MONDAY.plusDays(1));

    // then
    assertThat(schedule).hasSize(1);
  }

  @Test
  void shouldRejectScheduleRanges_thatAreReversedOrTooLong() {
    assertThatThrownBy(
            () -> bookingService.scheduleForStaffUser(STAFF_USER_ID, MONDAY, MONDAY.minusDays(1)))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(
            () -> bookingService.scheduleForStaffUser(STAFF_USER_ID, MONDAY, MONDAY.plusDays(31)))
        .isInstanceOf(InvalidRequestException.class);
  }

  @Test
  void shouldReturnNotFound_whenUserIsNotStaff() {
    // given
    when(staffRepository.findByUserId(CUSTOMER_ID)).thenReturn(Optional.empty());

    // when / then
    assertThatThrownBy(() -> bookingService.scheduleForStaffUser(CUSTOMER_ID, MONDAY, MONDAY))
        .isInstanceOf(ResourceNotFoundException.class);
  }

  @Test
  void shouldRefundPaidBooking_whenItIsCancelled() {
    // given
    Booking booking = booking(NINE);
    booking.confirm("pi_1");
    when(bookingRepository.findWithDetailsById(100L)).thenReturn(Optional.of(booking));

    // when
    var response = bookingService.cancel(100L, CUSTOMER_ID, false);

    // then
    verify(paymentService).refundForCancellation(booking);
    assertThat(response.status()).isEqualTo(BookingStatus.CANCELLED);
    verify(events)
        .publishEvent(
            new BookingCancelledEvent(100L, BookingCancelledEvent.Reason.BY_CUSTOMER, true));
  }

  @Test
  void shouldNotRefund_whenUnpaidBookingIsCancelled() {
    // given
    when(bookingRepository.findWithDetailsById(100L)).thenReturn(Optional.of(booking(NINE)));

    // when
    bookingService.cancel(100L, CUSTOMER_ID, false);

    // then
    verify(paymentService, never()).refundForCancellation(any());
    verify(paymentService).closeOpenCheckouts(any(Booking.class));
  }

  @Test
  void shouldReleaseHoldsThatExpiredBeforeNow_andNotifyCustomers() {
    // given: the hold ended a minute ago
    Booking expired = booking(NINE);
    ReflectionTestUtils.setField(expired, "holdExpiresAt", NOW.minus(Duration.ofMinutes(1)));
    when(bookingRepository.findExpiredHoldIds(eq(NOW), any(Limit.class))).thenReturn(List.of(100L));
    when(bookingRepository.findById(100L)).thenReturn(Optional.of(expired));

    // when
    int released = bookingService.releaseExpiredHolds();

    // then
    assertThat(released).isEqualTo(1);
    assertThat(expired.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    assertThat(expired.getHoldExpiresAt()).isNull();
    verify(events)
        .publishEvent(
            new BookingCancelledEvent(100L, BookingCancelledEvent.Reason.HOLD_EXPIRED, false));
  }

  @Test
  void shouldSkipBooking_whenItWasPaidBeforeReleaseCommitted() {
    // given: the booking was confirmed between the id query and the cancellation
    Booking paid = booking(NINE);
    paid.confirm("pi_1");
    when(bookingRepository.findExpiredHoldIds(eq(NOW), any(Limit.class))).thenReturn(List.of(100L));
    when(bookingRepository.findById(100L)).thenReturn(Optional.of(paid));

    // when
    int released = bookingService.releaseExpiredHolds();

    // then
    assertThat(released).isZero();
    assertThat(paid.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    verify(events, never()).publishEvent(any(Object.class));
  }
}
