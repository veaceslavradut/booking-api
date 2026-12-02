package dev.radut.booking.service;

import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.dto.ServiceOfferingRequest;
import dev.radut.booking.dto.ServiceOfferingResponse;
import dev.radut.booking.exception.ConflictException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.mapper.ServiceOfferingMapper;
import dev.radut.booking.repository.ServiceOfferingRepository;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The catalog of bookable services. */
@Service
@Transactional(readOnly = true)
public class ServiceOfferingService {

  static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "durationMinutes", "price");

  private static final String UNIQUE_NAME_CONSTRAINT = "uq_service_offerings_name";

  private final ServiceOfferingRepository serviceRepository;
  private final ServiceOfferingMapper serviceMapper;

  public ServiceOfferingService(
      ServiceOfferingRepository serviceRepository, ServiceOfferingMapper serviceMapper) {
    this.serviceRepository = serviceRepository;
    this.serviceMapper = serviceMapper;
  }

  public PageResponse<ServiceOfferingResponse> list(boolean includeInactive, Pageable pageable) {
    SortableFields.require(pageable, SORTABLE_FIELDS);
    Page<ServiceOffering> page =
        includeInactive
            ? serviceRepository.findAll(pageable)
            : serviceRepository.findByActiveTrue(pageable);
    return PageResponse.from(page.map(serviceMapper::toResponse));
  }

  /**
   * @param includeInactive whether a deactivated service may be returned; only admins see those,
   *     everyone else gets 404 as if it did not exist
   */
  public ServiceOfferingResponse get(long id, boolean includeInactive) {
    ServiceOffering service = findById(id);
    if (!includeInactive && !service.isActive()) {
      throw new ResourceNotFoundException("Service", id);
    }
    return serviceMapper.toResponse(service);
  }

  /** A missing {@code active} flag means a new service is active right away. */
  @Transactional
  public ServiceOfferingResponse create(ServiceOfferingRequest request) {
    String name = request.name().strip();
    if (serviceRepository.existsByNameIgnoreCase(name)) {
      throw duplicateName(name);
    }
    var service =
        new ServiceOffering(
            name, request.description(), request.durationMinutes(), request.price());
    if (Boolean.FALSE.equals(request.active())) {
      service.deactivate();
    }
    return serviceMapper.toResponse(saveAndFlush(service, name));
  }

  /**
   * A missing {@code active} flag keeps the current state, so editing the price of a retired
   * service does not publish it again by accident.
   */
  @Transactional
  public ServiceOfferingResponse update(long id, ServiceOfferingRequest request) {
    ServiceOffering service = findById(id);
    String name = request.name().strip();
    if (serviceRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
      throw duplicateName(name);
    }
    boolean active = request.active() == null ? service.isActive() : request.active();
    service.update(name, request.description(), request.durationMinutes(), request.price(), active);
    return serviceMapper.toResponse(saveAndFlush(service, name));
  }

  /** Soft delete: existing bookings keep their service, new ones can no longer use it. */
  @Transactional
  public void deactivate(long id) {
    findById(id).deactivate();
  }

  private ServiceOffering findById(long id) {
    return serviceRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("Service", id));
  }

  /** Flushes inside the try, so a concurrent duplicate surfaces here as a 409, not on commit. */
  private ServiceOffering saveAndFlush(ServiceOffering service, String name) {
    try {
      return serviceRepository.saveAndFlush(service);
    } catch (DataIntegrityViolationException e) {
      if (ConstraintViolations.violates(e, UNIQUE_NAME_CONSTRAINT)) {
        throw duplicateName(name, e);
      }
      throw e;
    }
  }

  private static ConflictException duplicateName(String name) {
    return new ConflictException("A service named '" + name + "' already exists");
  }

  private static ConflictException duplicateName(String name, Throwable cause) {
    return new ConflictException("A service named '" + name + "' already exists", cause);
  }
}
