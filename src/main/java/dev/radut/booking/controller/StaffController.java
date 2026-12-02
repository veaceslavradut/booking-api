package dev.radut.booking.controller;

import dev.radut.booking.dto.CreateStaffRequest;
import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.dto.StaffResponse;
import dev.radut.booking.dto.UpdateStaffRequest;
import dev.radut.booking.dto.WeeklyScheduleRequest;
import dev.radut.booking.service.StaffService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/staff")
@Tag(name = "Staff", description = "Staff members, their services and working hours")
public class StaffController {

  private final StaffService staffService;

  public StaffController(StaffService staffService) {
    this.staffService = staffService;
  }

  @GetMapping
  @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
  @Operation(summary = "List staff (public); admins can include inactive members")
  public PageResponse<StaffResponse> list(
      @Parameter(description = "Admin only") @RequestParam(defaultValue = "false")
          boolean includeInactive,
      @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pageable) {
    return staffService.list(includeInactive, pageable);
  }

  @GetMapping("/{id}")
  @Operation(
      summary = "Get a staff member with services and working hours",
      description = "Public; inactive staff members are visible to admins only.")
  public StaffResponse get(@PathVariable long id, Authentication authentication) {
    return staffService.get(id, Callers.isAdmin(authentication));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Create a staff member and their STAFF login (admin)")
  public StaffResponse create(@Valid @RequestBody CreateStaffRequest request) {
    return staffService.create(request);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Update name, active flag and services (admin)")
  public StaffResponse update(
      @PathVariable long id, @Valid @RequestBody UpdateStaffRequest request) {
    return staffService.update(id, request);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Deactivate a staff member (admin)",
      description = "Soft delete: hidden from the public list, existing bookings are kept.")
  public void deactivate(@PathVariable long id) {
    staffService.deactivate(id);
  }

  @PutMapping("/{id}/working-hours")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Replace the weekly working hours (admin)",
      description = "One interval per day of the week; days left out become days off.")
  public StaffResponse replaceWorkingHours(
      @PathVariable long id, @Valid @RequestBody WeeklyScheduleRequest request) {
    return staffService.replaceWorkingHours(id, request);
  }
}
