package dev.radut.booking.controller;

import dev.radut.booking.dto.BookingResponse;
import dev.radut.booking.dto.CreateBookingRequest;
import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Bookings", description = "Booking slots, cancelling and staff schedules")
public class BookingController {

  private final BookingService bookingService;

  public BookingController(BookingService bookingService) {
    this.bookingService = bookingService;
  }

  @PostMapping("/bookings")
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('CUSTOMER')")
  @Operation(
      summary = "Book a free slot (customer)",
      description =
          "startAt must be a slot start from GET /api/availability. The booking starts as"
              + " PENDING_PAYMENT and holds the slot. 409 if someone else took the slot first.")
  public BookingResponse create(
      @Valid @RequestBody CreateBookingRequest request, Authentication authentication) {
    return bookingService.create(Callers.userId(authentication), request);
  }

  @GetMapping("/bookings/me")
  @PreAuthorize("hasRole('CUSTOMER')")
  @Operation(summary = "List my bookings (customer), newest appointment first by default")
  public PageResponse<BookingResponse> listMine(
      Authentication authentication,
      @ParameterObject
          @PageableDefault(size = 20, sort = "startAt", direction = Sort.Direction.DESC)
          Pageable pageable) {
    return bookingService.listForCustomer(Callers.userId(authentication), pageable);
  }

  @GetMapping("/bookings/{id}")
  @Operation(
      summary = "Get a booking",
      description = "Visible to its customer, its staff member and admins; 404 for anyone else.")
  public BookingResponse get(@PathVariable long id, Authentication authentication) {
    return bookingService.get(id, Callers.userId(authentication), Callers.isAdmin(authentication));
  }

  @PostMapping("/bookings/{id}/cancel")
  @PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN')")
  @Operation(
      summary = "Cancel a booking that has not started (its customer or an admin)",
      description = "Frees the slot. 409 if the booking already started or was cancelled.")
  public BookingResponse cancel(@PathVariable long id, Authentication authentication) {
    return bookingService.cancel(
        id, Callers.userId(authentication), Callers.isAdmin(authentication));
  }

  @GetMapping("/staff/me/bookings")
  @PreAuthorize("hasRole('STAFF')")
  @Operation(
      summary = "My schedule (staff): live bookings between two days, inclusive",
      description = "Days are in the business calendar; the range is at most 31 days.")
  public List<BookingResponse> mySchedule(
      Authentication authentication,
      @Parameter(example = "2026-12-07")
          @RequestParam
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate from,
      @Parameter(example = "2026-12-13")
          @RequestParam
          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate to) {
    return bookingService.scheduleForStaffUser(Callers.userId(authentication), from, to);
  }
}
