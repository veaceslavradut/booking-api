package dev.radut.booking.repository;

import dev.radut.booking.domain.Booking;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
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

  /** Ids of unpaid bookings whose hold has run out, oldest first. */
  @Query(
      """
      select b.id from Booking b
      where b.status = dev.radut.booking.domain.BookingStatus.PENDING_PAYMENT
        and b.holdExpiresAt <= :now
      order by b.holdExpiresAt
      """)
  List<Long> findExpiredHoldIds(Instant now, Limit limit);

  /** Marks paid bookings that have ended as completed; bumps the version like an entity update. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      """
      update Booking b
      set b.status = dev.radut.booking.domain.BookingStatus.COMPLETED, b.version = b.version + 1
      where b.status = dev.radut.booking.domain.BookingStatus.CONFIRMED and b.endAt <= :now
      """)
  int completeFinished(Instant now);
}
