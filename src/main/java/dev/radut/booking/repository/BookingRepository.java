package dev.radut.booking.repository;

import dev.radut.booking.domain.Booking;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface BookingRepository extends JpaRepository<Booking, Long> {

  String LIVE_FOR_STAFF_BETWEEN =
      """
      select b from Booking b
      where b.staff.id = :staffId
        and b.status <> dev.radut.booking.domain.BookingStatus.CANCELLED
        and b.startAt < :to and b.endAt > :from
      order by b.startAt
      """;

  /**
   * Bookings that keep the staff member busy somewhere inside {@code [from, to)}. Loads only the
   * bookings themselves, which is all the slot calculation needs.
   */
  @Query(LIVE_FOR_STAFF_BETWEEN)
  List<Booking> findLiveForStaffBetween(long staffId, Instant from, Instant to);

  /** Same as {@link #findLiveForStaffBetween}, with everything a response shows in one query. */
  @Query(LIVE_FOR_STAFF_BETWEEN)
  @EntityGraph(attributePaths = {"service", "staff.user", "customer"})
  List<Booking> findScheduleForStaffBetween(long staffId, Instant from, Instant to);

  @EntityGraph(attributePaths = {"service", "staff.user", "customer"})
  Page<Booking> findByCustomerId(long customerId, Pageable pageable);

  @EntityGraph(attributePaths = {"service", "staff.user", "customer"})
  Optional<Booking> findWithDetailsById(long id);

  /**
   * Loads a booking and increments its version on commit even if nothing else changes, so two
   * transactions that both start a checkout for it cannot both commit. No entity graph: the lock
   * mode would apply to the fetched associations too, and users have no version.
   */
  @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
  Optional<Booking> findForCheckoutById(long id);

  /**
   * Cancels every unpaid booking whose hold has run out, in one statement. The version is bumped,
   * so a payment confirmation racing with this update fails its optimistic lock and is retried.
   *
   * @return how many bookings were cancelled
   */
  @Modifying
  @Query(
      """
      update Booking b
      set b.status = dev.radut.booking.domain.BookingStatus.CANCELLED,
          b.cancelledAt = :now,
          b.holdExpiresAt = null,
          b.version = b.version + 1
      where b.status = dev.radut.booking.domain.BookingStatus.PENDING_PAYMENT
        and b.holdExpiresAt <= :now
      """)
  int cancelExpiredHolds(Instant now);
}
