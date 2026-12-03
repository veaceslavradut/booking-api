package dev.radut.booking.service;

import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.config.PaymentProperties;
import dev.radut.booking.domain.Booking;
import dev.radut.booking.domain.BookingStatus;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.dto.BookingResponse;
import dev.radut.booking.dto.CreateBookingRequest;
import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.exception.ConflictException;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.mapper.BookingMapper;
import dev.radut.booking.repository.BookingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import dev.radut.booking.repository.UserRepository;
import dev.radut.booking.service.AvailabilityService.DayPlan;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creating, viewing and cancelling bookings.
 *
 * <p>Double booking is prevented twice: the slot is checked against existing bookings first, which
 * gives a clear error in the common case, and the {@code ex_bookings_staff_overlap} exclusion
 * constraint rejects the insert when two requests pass that check at the same moment.
 */
@Service
@Transactional(readOnly = true)
public class BookingService {

  private static final int HOLD_RELEASE_BATCH = 100;

  private static final Logger LOG = LoggerFactory.getLogger(BookingService.class);

  static final Set<String> SORTABLE_FIELDS = Set.of("startAt", "createdAt");
  static final int MAX_SCHEDULE_DAYS = 31;

  private final BookingRepository bookingRepository;
  private final StaffMemberRepository staffRepository;
  private final UserRepository userRepository;
  private final AvailabilityService availabilityService;
  private final BookingMapper bookingMapper;
  private final ZoneId businessZone;
  private final PaymentService paymentService;
  private final Duration holdTimeout;
  private final String currency;
  private final Clock clock;
  private final ApplicationEventPublisher events;
  private final TransactionTemplate writeTransaction;

  public BookingService(
      BookingRepository bookingRepository,
      StaffMemberRepository staffRepository,
      UserRepository userRepository,
      AvailabilityService availabilityService,
      BookingMapper bookingMapper,
      PaymentService paymentService,
      BusinessProperties business,
      PaymentProperties payments,
      Clock clock,
      ApplicationEventPublisher events,
      PlatformTransactionManager transactionManager) {
    this.bookingRepository = bookingRepository;
    this.staffRepository = staffRepository;
    this.userRepository = userRepository;
    this.availabilityService = availabilityService;
    this.bookingMapper = bookingMapper;
    this.businessZone = business.timeZone();
    this.paymentService = paymentService;
    this.holdTimeout = payments.holdTimeout();
    this.currency = payments.currency();
    this.clock = clock;
    this.events = events;
    this.writeTransaction = new TransactionTemplate(transactionManager);
  }

  /**
   * Books a slot for the customer. The booking waits for payment ({@code PENDING_PAYMENT}) and
   * holds the slot for {@code app.payments.hold-timeout}; unpaid holds are released by {@link
   * #releaseExpiredHolds()}. The service price is copied into the booking.
   *
   * @throws InvalidRequestException if the start is not one of the slots availability offers
   * @throws ConflictException if the slot is already taken
   */
  @Transactional
  public BookingResponse create(long customerId, CreateBookingRequest request) {
    Instant start = request.startAt().toInstant();
    DayPlan plan =
        availabilityService.planDay(
            request.serviceId(), request.staffId(), availabilityService.businessDate(start));
    TimeInterval slot =
        plan.candidates().stream()
            .filter(candidate -> candidate.start().equals(start))
            .findFirst()
            .orElseThrow(
                () ->
                    new InvalidRequestException(
                        "startAt is not a bookable start time; pick one from GET"
                            + " /api/availability"));
    if (!plan.free().contains(slot)) {
      throw slotTaken(null);
    }

    var booking =
        new Booking(
            userRepository.getReferenceById(customerId),
            plan.staff(),
            plan.service(),
            slot.start(),
            slot.end(),
            plan.service().getPrice(),
            currency,
            clock.instant().plus(holdTimeout));
    try {
      bookingRepository.saveAndFlush(booking);
    } catch (DataIntegrityViolationException e) {
      // Another request booked an overlapping slot between our check and this insert.
      if (ConstraintViolations.violatesExclusion(e)) {
        throw slotTaken(e);
      }
      throw e;
    } catch (PessimisticLockingFailureException e) {
      // Concurrent inserts into an exclusion constraint can wait on each other; PostgreSQL then
      // aborts one of them with "deadlock detected". The other one gets the slot.
      throw slotTaken(e);
    }
    return bookingMapper.toResponse(booking);
  }

  public PageResponse<BookingResponse> listForCustomer(long customerId, Pageable pageable) {
    SortableFields.require(pageable, SORTABLE_FIELDS);
    return PageResponse.from(
        bookingRepository.findByCustomerId(customerId, pageable).map(bookingMapper::toResponse));
  }

  /**
   * Visible to its customer, the staff member it is with, and admins; everyone else gets 404 so
   * booking ids cannot be probed.
   */
  public BookingResponse get(long id, long callerId, boolean admin) {
    Booking booking = findBooking(id);
    boolean visible =
        admin
            || isCustomer(booking, callerId)
            || booking.getStaff().getUser().getId().equals(callerId);
    if (!visible) {
      throw notFound(id);
    }
    return bookingMapper.toResponse(booking);
  }

  /**
   * Cancels a booking that has not started yet; only its customer or an admin may do it. A paid
   * booking is refunded in full.
   */
  @Transactional
  public BookingResponse cancel(long id, long callerId, boolean admin) {
    Booking booking = findBooking(id);
    if (!admin && !isCustomer(booking, callerId)) {
      throw notFound(id);
    }
    if (!booking.isCancellable()) {
      throw new ConflictException("A " + booking.getStatus() + " booking cannot be cancelled");
    }
    Instant now = clock.instant();
    if (!booking.getStartAt().isAfter(now)) {
      throw new ConflictException("The booking has already started and cannot be cancelled");
    }
    boolean paid = booking.getStatus() == BookingStatus.CONFIRMED;
    if (paid) {
      paymentService.refundForCancellation(booking);
    } else {
      // An open checkout page would otherwise still take the customer's money.
      paymentService.closeOpenCheckouts(booking);
    }
    booking.cancel(now);
    BookingCancelledEvent.Reason reason =
        isCustomer(booking, callerId)
            ? BookingCancelledEvent.Reason.BY_CUSTOMER
            : BookingCancelledEvent.Reason.BY_ADMIN;
    events.publishEvent(new BookingCancelledEvent(booking.getId(), reason, paid));
    return bookingMapper.toResponse(booking);
  }

  /**
   * The live (not cancelled) bookings of the staff member linked to this user account.
   *
   * @param from first day, inclusive, of the business calendar
   * @param to last day, inclusive; the range covers at most {@value #MAX_SCHEDULE_DAYS} days
   */
  public List<BookingResponse> scheduleForStaffUser(long userId, LocalDate from, LocalDate to) {
    if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_SCHEDULE_DAYS) {
      throw new InvalidRequestException(
          "to must be on or after from, and the range at most " + MAX_SCHEDULE_DAYS + " days");
    }
    StaffMember staff =
        staffRepository
            .findByUserId(userId)
            .orElseThrow(() -> new ResourceNotFoundException("Staff member for user", userId));
    return bookingRepository
        .findScheduleForStaffBetween(
            staff.getId(),
            from.atStartOfDay(businessZone).toInstant(),
            to.plusDays(1).atStartOfDay(businessZone).toInstant())
        .stream()
        .map(bookingMapper::toResponse)
        .toList();
  }

  /**
   * Marks paid bookings whose appointment has ended as {@code COMPLETED}.
   *
   * @return how many bookings were completed
   */
  @Transactional
  public int completeFinishedBookings() {
    return bookingRepository.completeFinished(clock.instant());
  }

  /**
   * Cancels unpaid bookings whose hold has run out, so their slots can be booked again. Each
   * booking is cancelled in its own transaction: if a payment confirms one of them at the same
   * moment (or another instance runs this job), the version check rejects only that one, and the
   * others are still released.
   *
   * @return how many bookings were released
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public int releaseExpiredHolds() {
    int released = 0;
    List<Long> ids;
    do {
      ids = bookingRepository.findExpiredHoldIds(clock.instant(), Limit.of(HOLD_RELEASE_BATCH));
      for (long id : ids) {
        if (releaseExpiredHold(id)) {
          released++;
        }
      }
    } while (ids.size() == HOLD_RELEASE_BATCH && released > 0);
    return released;
  }

  private boolean releaseExpiredHold(long id) {
    try {
      return Boolean.TRUE.equals(
          writeTransaction.execute(
              status ->
                  bookingRepository
                      .findById(id)
                      .filter(booking -> booking.isHoldExpired(clock.instant()))
                      .map(
                          booking -> {
                            booking.cancel(clock.instant());
                            events.publishEvent(
                                new BookingCancelledEvent(
                                    id, BookingCancelledEvent.Reason.HOLD_EXPIRED, false));
                            return true;
                          })
                      .orElse(false)));
    } catch (ObjectOptimisticLockingFailureException e) {
      LOG.info("Booking {} changed while its hold was being released; skipped", id);
      return false;
    }
  }

  private Booking findBooking(long id) {
    return bookingRepository.findWithDetailsById(id).orElseThrow(() -> notFound(id));
  }

  private static boolean isCustomer(Booking booking, long userId) {
    return booking.getCustomer().getId().equals(userId);
  }

  private static ResourceNotFoundException notFound(long id) {
    return new ResourceNotFoundException("Booking", id);
  }

  private static ConflictException slotTaken(Throwable cause) {
    return new ConflictException(
        "This slot has just been booked by someone else; pick another one", cause);
  }
}
