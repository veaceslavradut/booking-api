package dev.radut.booking.mapper;

import dev.radut.booking.config.BusinessProperties;
import dev.radut.booking.domain.Booking;
import dev.radut.booking.dto.BookingResponse;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

@Component
public class BookingMapper {

  private final ZoneId businessZone;

  public BookingMapper(BusinessProperties business) {
    this.businessZone = business.timeZone();
  }

  public BookingResponse toResponse(Booking booking) {
    return new BookingResponse(
        booking.getId(),
        booking.getStatus(),
        booking.getService().getId(),
        booking.getService().getName(),
        booking.getStaff().getId(),
        booking.getStaff().getUser().getFullName(),
        booking.getCustomer().getId(),
        booking.getCustomer().getFullName(),
        OffsetDateTime.ofInstant(booking.getStartAt(), businessZone),
        OffsetDateTime.ofInstant(booking.getEndAt(), businessZone),
        booking.getPrice(),
        booking.getCurrency(),
        booking.getHoldExpiresAt(),
        booking.getCreatedAt());
  }
}
