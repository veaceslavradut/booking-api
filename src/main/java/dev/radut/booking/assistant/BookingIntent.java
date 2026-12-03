package dev.radut.booking.assistant;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * What a customer asked for, as far as it could be understood. Every field is optional.
 *
 * @param service a service name, ideally exactly as in the catalog
 * @param staff a staff member's name
 * @param date a day of the business calendar
 * @param earliest the appointment must not start before this local time
 * @param latest the appointment must end by this local time
 */
public record BookingIntent(
    String service, String staff, LocalDate date, LocalTime earliest, LocalTime latest) {

  public static BookingIntent empty() {
    return new BookingIntent(null, null, null, null, null);
  }
}
