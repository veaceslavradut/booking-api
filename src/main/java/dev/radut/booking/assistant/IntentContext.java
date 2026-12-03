package dev.radut.booking.assistant;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * What a parser needs to know to understand a request: relative dates ("tomorrow") depend on today,
 * and names are matched against the catalog.
 *
 * @param today today in the business time zone
 * @param services names of the active services
 * @param staff full names of the active staff members
 */
public record IntentContext(
    LocalDate today, ZoneId businessZone, List<String> services, List<String> staff) {}
