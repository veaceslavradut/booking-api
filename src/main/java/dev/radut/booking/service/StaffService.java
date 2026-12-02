package dev.radut.booking.service;

import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.StaffMember.TimeRange;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.CreateStaffRequest;
import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.dto.StaffResponse;
import dev.radut.booking.dto.UpdateStaffRequest;
import dev.radut.booking.dto.WeeklyScheduleRequest;
import dev.radut.booking.dto.WorkingHoursRequest;
import dev.radut.booking.exception.ConflictException;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.mapper.StaffMapper;
import dev.radut.booking.repository.ServiceOfferingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import java.time.DayOfWeek;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Staff members, the services they provide and their weekly working hours. */
@Service
@Transactional(readOnly = true)
public class StaffService {

  static final Set<String> SORTABLE_FIELDS = Set.of("id");

  private static final String UNIQUE_DAY_CONSTRAINT = "uq_working_hours_staff_day";

  private final StaffMemberRepository staffRepository;
  private final ServiceOfferingRepository serviceRepository;
  private final UserAccountService userAccountService;
  private final StaffMapper staffMapper;

  public StaffService(
      StaffMemberRepository staffRepository,
      ServiceOfferingRepository serviceRepository,
      UserAccountService userAccountService,
      StaffMapper staffMapper) {
    this.staffRepository = staffRepository;
    this.serviceRepository = serviceRepository;
    this.userAccountService = userAccountService;
    this.staffMapper = staffMapper;
  }

  public PageResponse<StaffResponse> list(boolean includeInactive, Pageable pageable) {
    SortableFields.require(pageable, SORTABLE_FIELDS);
    Page<StaffMember> page =
        includeInactive
            ? staffRepository.findAll(pageable)
            : staffRepository.findByActiveTrue(pageable);
    return PageResponse.from(page.map(staffMapper::toResponse));
  }

  /**
   * @param includeInactive whether a deactivated staff member may be returned; only admins see
   *     those, everyone else gets 404 as if they did not exist
   */
  public StaffResponse get(long id, boolean includeInactive) {
    StaffMember staff = findById(id);
    if (!includeInactive && !staff.isActive()) {
      throw new ResourceNotFoundException("Staff member", id);
    }
    return staffMapper.toResponse(staff);
  }

  /**
   * Creates the STAFF login account and the staff member in one transaction, so a failure leaves
   * neither behind. Staff onboarding is a rare admin action, so hashing inside the transaction is
   * acceptable here.
   */
  @Transactional
  public StaffResponse create(CreateStaffRequest request) {
    List<ServiceOffering> services = loadServices(request.serviceIds());
    User user =
        userAccountService.createAccount(
            request.email(), request.password(), request.fullName(), Role.STAFF);
    var staff = new StaffMember(user);
    staff.replaceServices(services);
    return staffMapper.toResponse(staffRepository.save(staff));
  }

  @Transactional
  public StaffResponse update(long id, UpdateStaffRequest request) {
    StaffMember staff = findById(id);
    staff.getUser().changeFullName(request.fullName().strip());
    staff.replaceServices(loadServices(request.serviceIds()));
    if (request.active()) {
      staff.activate();
    } else {
      staff.deactivate();
    }
    return staffMapper.toResponse(staff);
  }

  /**
   * Soft delete: the person disappears from the public catalog but keeps their bookings. Their
   * STAFF login keeps working on purpose, so they can still see their past schedule.
   */
  @Transactional
  public void deactivate(long id) {
    findById(id).deactivate();
  }

  @Transactional
  public StaffResponse replaceWorkingHours(long id, WeeklyScheduleRequest request) {
    StaffMember staff = findById(id);
    Map<DayOfWeek, TimeRange> schedule = new EnumMap<>(DayOfWeek.class);
    for (WorkingHoursRequest day : request.days()) {
      var range = new TimeRange(day.startTime(), day.endTime());
      if (schedule.put(day.dayOfWeek(), range) != null) {
        throw new InvalidRequestException(
            day.dayOfWeek() + " appears more than once; send one interval per day");
      }
    }
    staff.replaceWorkingHours(schedule);
    try {
      staffRepository.flush();
    } catch (DataIntegrityViolationException e) {
      // Another request added the same day between our read and this flush.
      if (ConstraintViolations.violates(e, UNIQUE_DAY_CONSTRAINT)) {
        throw new ConflictException("The schedule was changed concurrently; please retry", e);
      }
      throw e;
    }
    return staffMapper.toResponse(staff);
  }

  private StaffMember findById(long id) {
    return staffRepository
        .findById(id)
        .orElseThrow(() -> new ResourceNotFoundException("Staff member", id));
  }

  /** Only active services can be assigned, so customers never see a service they cannot book. */
  private List<ServiceOffering> loadServices(Set<Long> ids) {
    List<ServiceOffering> services = serviceRepository.findAllById(ids);
    if (services.size() != ids.size()) {
      Set<Long> unknown = new TreeSet<>(ids);
      services.forEach(service -> unknown.remove(service.getId()));
      throw new InvalidRequestException("Unknown service ids: " + unknown);
    }
    Set<Long> inactive = new TreeSet<>();
    services.stream()
        .filter(service -> !service.isActive())
        .forEach(service -> inactive.add(service.getId()));
    if (!inactive.isEmpty()) {
      throw new InvalidRequestException("Inactive services cannot be assigned: " + inactive);
    }
    return services;
  }
}
