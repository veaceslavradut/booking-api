package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.CreateStaffRequest;
import dev.radut.booking.dto.StaffResponse.ServiceSummary;
import dev.radut.booking.dto.UpdateStaffRequest;
import dev.radut.booking.dto.WeeklyScheduleRequest;
import dev.radut.booking.dto.WorkingHoursRequest;
import dev.radut.booking.dto.WorkingHoursResponse;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.mapper.StaffMapper;
import dev.radut.booking.repository.ServiceOfferingRepository;
import dev.radut.booking.repository.StaffMemberRepository;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class StaffServiceTest {

  @Mock private StaffMemberRepository staffRepository;
  @Mock private ServiceOfferingRepository serviceRepository;
  @Mock private UserAccountService userAccountService;

  private StaffService staffService;

  @BeforeEach
  void setUp() {
    staffService =
        new StaffService(staffRepository, serviceRepository, userAccountService, new StaffMapper());
  }

  private static ServiceOffering service(long id, String name) {
    var service = new ServiceOffering(name, null, 30, new BigDecimal("20.00"));
    ReflectionTestUtils.setField(service, "id", id);
    return service;
  }

  private static StaffMember staff() {
    return new StaffMember(new User("anna@example.com", "{bcrypt}hash", "Anna", Role.STAFF));
  }

  private static WorkingHoursRequest hours(DayOfWeek day, String start, String end) {
    return new WorkingHoursRequest(day, LocalTime.parse(start), LocalTime.parse(end));
  }

  @Test
  void shouldCreateStaffAccountAndLinkServices() {
    // given
    var request = new CreateStaffRequest("anna@example.com", "Staff-pass", "Anna", Set.of(1L, 2L));
    when(serviceRepository.findAllById(Set.of(1L, 2L)))
        .thenReturn(List.of(service(1, "Haircut"), service(2, "Beard trim")));
    when(userAccountService.createAccount("anna@example.com", "Staff-pass", "Anna", Role.STAFF))
        .thenReturn(new User("anna@example.com", "{bcrypt}hash", "Anna", Role.STAFF));
    when(staffRepository.save(any(StaffMember.class))).thenAnswer(call -> call.getArgument(0));

    // when
    var response = staffService.create(request);

    // then
    assertThat(response.fullName()).isEqualTo("Anna");
    assertThat(response.active()).isTrue();
    assertThat(response.services())
        .extracting(ServiceSummary::name)
        .containsExactly("Beard trim", "Haircut");
  }

  @Test
  void shouldRejectUnknownServiceIds_beforeCreatingTheAccount() {
    // given
    var request = new CreateStaffRequest("anna@example.com", "Staff-pass", "Anna", Set.of(1L, 9L));
    when(serviceRepository.findAllById(Set.of(1L, 9L))).thenReturn(List.of(service(1, "Haircut")));

    // when / then
    assertThatThrownBy(() -> staffService.create(request))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessage("Unknown service ids: [9]");
    verifyNoInteractions(userAccountService);
  }

  @Test
  void shouldRenameReplaceServicesAndDeactivate_whenUpdating() {
    // given
    StaffMember staff = staff();
    staff.replaceServices(List.of(service(1, "Haircut")));
    when(staffRepository.findById(5L)).thenReturn(Optional.of(staff));
    when(serviceRepository.findAllById(Set.of(2L))).thenReturn(List.of(service(2, "Beard trim")));

    // when
    var response =
        staffService.update(5L, new UpdateStaffRequest(" Anna Novak ", false, Set.of(2L)));

    // then
    assertThat(response.fullName()).isEqualTo("Anna Novak");
    assertThat(response.active()).isFalse();
    assertThat(response.services()).extracting(ServiceSummary::name).containsExactly("Beard trim");
  }

  @Test
  void shouldReactivate_whenUpdatingWithActiveTrue() {
    // given
    StaffMember staff = staff();
    staff.deactivate();
    when(staffRepository.findById(5L)).thenReturn(Optional.of(staff));
    when(serviceRepository.findAllById(Set.of())).thenReturn(List.of());

    // when
    var response = staffService.update(5L, new UpdateStaffRequest("Anna", true, Set.of()));

    // then
    assertThat(response.active()).isTrue();
  }

  @Test
  void shouldReplaceWeeklySchedule() {
    // given
    when(staffRepository.findById(5L)).thenReturn(Optional.of(staff()));
    var request =
        new WeeklyScheduleRequest(
            List.of(
                hours(DayOfWeek.FRIDAY, "12:00", "20:00"),
                hours(DayOfWeek.MONDAY, "09:00", "17:00")));

    // when
    var response = staffService.replaceWorkingHours(5L, request);

    // then: sorted by weekday
    assertThat(response.workingHours())
        .extracting(WorkingHoursResponse::dayOfWeek)
        .containsExactly(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    verify(staffRepository).flush();
  }

  @Test
  void shouldRejectSchedule_whenADayAppearsTwice() {
    // given
    StaffMember staff = staff();
    when(staffRepository.findById(5L)).thenReturn(Optional.of(staff));
    var request =
        new WeeklyScheduleRequest(
            List.of(
                hours(DayOfWeek.MONDAY, "09:00", "12:00"),
                hours(DayOfWeek.MONDAY, "13:00", "17:00")));

    // when / then
    assertThatThrownBy(() -> staffService.replaceWorkingHours(5L, request))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessageContaining("MONDAY appears more than once");
    assertThat(staff.getWorkingHours()).isEmpty();
    verify(staffRepository, never()).flush();
  }

  @Test
  void shouldThrowNotFound_whenStaffMemberDoesNotExist() {
    // given
    when(staffRepository.findById(99L)).thenReturn(Optional.empty());

    // when / then
    assertThatThrownBy(() -> staffService.deactivate(99L))
        .isInstanceOf(ResourceNotFoundException.class)
        .hasMessage("Staff member 99 not found");
  }

  @Test
  void shouldRejectInactiveServices_whenAssigning() {
    // given
    ServiceOffering retired = service(3, "Perm");
    retired.deactivate();
    when(staffRepository.findById(5L)).thenReturn(Optional.of(staff()));
    when(serviceRepository.findAllById(Set.of(3L))).thenReturn(List.of(retired));

    // when / then
    assertThatThrownBy(
            () -> staffService.update(5L, new UpdateStaffRequest("Anna", true, Set.of(3L))))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessage("Inactive services cannot be assigned: [3]");
  }

  @Test
  void shouldHideInactiveStaff_fromNonAdmins() {
    // given
    StaffMember staff = staff();
    staff.deactivate();
    when(staffRepository.findById(5L)).thenReturn(Optional.of(staff));

    // when / then
    assertThatThrownBy(() -> staffService.get(5L, false))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThat(staffService.get(5L, true).active()).isFalse();
  }

  @Test
  void shouldListOnlyBookableServices_inStaffResponse() {
    // given
    StaffMember staff = staff();
    ServiceOffering retired = service(3, "Perm");
    staff.replaceServices(List.of(service(1, "Haircut"), retired));
    retired.deactivate();
    when(staffRepository.findById(5L)).thenReturn(Optional.of(staff));

    // when
    var response = staffService.get(5L, true);

    // then
    assertThat(response.services()).extracting(ServiceSummary::name).containsExactly("Haircut");
  }
}
