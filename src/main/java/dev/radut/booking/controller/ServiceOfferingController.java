package dev.radut.booking.controller;

import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.dto.ServiceOfferingRequest;
import dev.radut.booking.dto.ServiceOfferingResponse;
import dev.radut.booking.service.ServiceOfferingService;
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
@RequestMapping("/api/services")
@Tag(name = "Services", description = "Catalog of bookable services")
public class ServiceOfferingController {

  private final ServiceOfferingService serviceOfferingService;

  public ServiceOfferingController(ServiceOfferingService serviceOfferingService) {
    this.serviceOfferingService = serviceOfferingService;
  }

  @GetMapping
  @PreAuthorize("!#includeInactive or hasRole('ADMIN')")
  @Operation(summary = "List services (public); admins can include inactive ones")
  public PageResponse<ServiceOfferingResponse> list(
      @Parameter(description = "Admin only") @RequestParam(defaultValue = "false")
          boolean includeInactive,
      @ParameterObject @PageableDefault(size = 20, sort = "name") Pageable pageable) {
    return serviceOfferingService.list(includeInactive, pageable);
  }

  @GetMapping("/{id}")
  @Operation(summary = "Get a service (public; inactive ones only for admins)")
  public ServiceOfferingResponse get(@PathVariable long id, Authentication authentication) {
    return serviceOfferingService.get(id, Callers.isAdmin(authentication));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Create a service (admin)")
  public ServiceOfferingResponse create(@Valid @RequestBody ServiceOfferingRequest request) {
    return serviceOfferingService.create(request);
  }

  @PutMapping("/{id}")
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "Replace a service (admin)")
  public ServiceOfferingResponse update(
      @PathVariable long id, @Valid @RequestBody ServiceOfferingRequest request) {
    return serviceOfferingService.update(id, request);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(
      summary = "Deactivate a service (admin)",
      description = "Soft delete: existing bookings keep it, new bookings cannot use it.")
  public void deactivate(@PathVariable long id) {
    serviceOfferingService.deactivate(id);
  }
}
