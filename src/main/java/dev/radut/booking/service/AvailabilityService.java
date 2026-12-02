package dev.radut.booking.service;

import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.dto.AvailabilityResponse;
import dev.radut.booking.dto.AvailabilityResponse.Slot;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.repository.ServiceOfferingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds free slots. Working hours are local times of the business time zone; they are turned into
 * instants first, the slots are computed on the timeline, and only the response is converted into
 * the zone the caller wants to see.
 */
@Service
@Transactional(readOnly = true)
public class AvailabilityService {

  private final ServiceOfferingRepository serviceRepository;
  private final StaffMemberRepository staffRepository;
  private final BusinessProperties business;
  private final Clock clock;

  public AvailabilityService(
      ServiceOfferingRepository serviceRepository,
      StaffMemberRepository staffRepository,
      BusinessProperties business,
      Clock clock) {
    this.serviceRepository = serviceRepository;
    this.staffRepository = staffRepository;
    this.business = business;
    this.clock = clock;
  }

  /**
   * Lists the slots in which the staff member can perform the service on the given day.
   *
   * @param date a day of the business calendar, from today up to the booking horizon
   * @param timeZone an IANA zone id (e.g. {@code America/New_York}) to express the slots in, or
   *     {@code null} for the business time zone
   * @throws ResourceNotFoundException if the service or staff member is unknown or inactive
   * @throws InvalidRequestException if the date or zone is not acceptable, or the staff member does
   *     not provide the service
   */
  public AvailabilityResponse findFreeSlots(
      long serviceId, long staffId, LocalDate date, String timeZone) {
    ZoneId displayZone = timeZone == null ? business.timeZone() : parseZone(timeZone);
    requireWithinHorizon(date);
    ServiceOffering service = findActiveService(serviceId);
    StaffMember staff = findActiveStaff(staffId);
    if (staff.getServices().stream().noneMatch(s -> s.getId().equals(service.getId()))) {
      throw new InvalidRequestException(
          "Staff member " + staffId + " does not provide service " + serviceId);
    }

    Duration duration = Duration.ofMinutes(service.getDurationMinutes());
    List<Slot> slots =
        workingWindow(staff, date)
            .map(
                window ->
                    SlotCalculator.freeSlots(
                        window, duration, business.slotStep(), busyIntervals(), clock.instant()))
            .orElse(List.of())
            .stream()
            .map(slot -> toSlot(slot, displayZone))
            .toList();

    return new AvailabilityResponse(
        serviceId,
        staffId,
        date,
        business.timeZone().getId(),
        displayZone.getId(),
        service.getDurationMinutes(),
        slots);
  }

  private void requireWithinHorizon(LocalDate date) {
    LocalDate today = LocalDate.now(clock.withZone(business.timeZone()));
    LocalDate last = today.plus(business.bookingHorizon());
    if (date.isBefore(today) || date.isAfter(last)) {
      throw new InvalidRequestException(
          "date must be between " + today + " and " + last + " (business calendar)");
    }
  }

  /**
   * The working interval of that day as instants. {@link ZonedDateTime#of} moves a local time that
   * falls into a daylight saving gap forward by the length of the gap. That can push a very short
   * shift's start past its end (03:30-04:15 when 03:00-04:00 is skipped), and then the staff member
   * simply has no working time that day.
   */
  private Optional<TimeInterval> workingWindow(StaffMember staff, LocalDate date) {
    ZoneId zone = business.timeZone();
    return staff.getWorkingHours().stream()
        .filter(hours -> hours.getDayOfWeek() == date.getDayOfWeek())
        .findFirst()
        .flatMap(
            hours -> {
              Instant start = ZonedDateTime.of(date, hours.getStartTime(), zone).toInstant();
              Instant end = ZonedDateTime.of(date, hours.getEndTime(), zone).toInstant();
              return start.isBefore(end)
                  ? Optional.of(new TimeInterval(start, end))
                  : Optional.empty();
            });
  }

  /** Bookings arrive with the bookings feature; until then the whole working window is free. */
  private static List<TimeInterval> busyIntervals() {
    return List.of();
  }

  private ServiceOffering findActiveService(long id) {
    return serviceRepository
        .findById(id)
        .filter(ServiceOffering::isActive)
        .orElseThrow(() -> new ResourceNotFoundException("Service", id));
  }

  private StaffMember findActiveStaff(long id) {
    return staffRepository
        .findWithScheduleById(id)
        .filter(StaffMember::isActive)
        .orElseThrow(() -> new ResourceNotFoundException("Staff member", id));
  }

  /** The raw input is not echoed back: it is unbounded user text. */
  private static ZoneId parseZone(String timeZone) {
    try {
      return ZoneId.of(timeZone);
    } catch (DateTimeException e) {
      throw new InvalidRequestException(
          "Unknown time zone; use an IANA id such as Europe/Chisinau", e);
    }
  }

  private static Slot toSlot(TimeInterval slot, ZoneId zone) {
    return new Slot(
        OffsetDateTime.ofInstant(slot.start(), zone), OffsetDateTime.ofInstant(slot.end(), zone));
  }
}
