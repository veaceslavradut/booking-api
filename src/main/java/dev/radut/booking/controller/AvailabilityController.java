package dev.radut.booking.controller;

import dev.radut.booking.dto.AvailabilityResponse;
import dev.radut.booking.service.AvailabilityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/availability")
@Tag(name = "Availability", description = "Free slots customers can book")
public class AvailabilityController {

  private final AvailabilityService availabilityService;

  public AvailabilityController(AvailabilityService availabilityService) {
    this.availabilityService = availabilityService;
  }

  @GetMapping
  @Operation(
      summary = "Free slots for a service with a staff member on one day (public)",
      description =
          "Slots follow the staff member's working hours and the service duration, and slots that"
              + " already started are left out. Times carry a UTC offset, so any client can"
              + " convert them; pass timeZone to get them in the customer's zone directly.")
  public AvailabilityResponse findFreeSlots(
      @RequestParam long serviceId,
      @RequestParam long staffId,
      @Parameter(description = "A day of the business calendar", example = "2026-12-07")
          @RequestParam
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date,
      @Parameter(
              description = "IANA time zone to express the slots in; defaults to the business zone",
              example = "America/New_York")
          @RequestParam(required = false)
          String timeZone) {
    return availabilityService.findFreeSlots(serviceId, staffId, date, timeZone);
  }
}
