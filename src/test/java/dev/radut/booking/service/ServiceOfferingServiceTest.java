package dev.radut.booking.service;

import static dev.radut.booking.service.UserAccountServiceTest.constraintViolation;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.dto.ServiceOfferingRequest;
import dev.radut.booking.exception.ConflictException;
import dev.radut.booking.exception.InvalidRequestException;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.mapper.ServiceOfferingMapper;
import dev.radut.booking.repository.ServiceOfferingRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class ServiceOfferingServiceTest {

  @Mock private ServiceOfferingRepository serviceRepository;

  private ServiceOfferingService serviceOfferingService;

  @BeforeEach
  void setUp() {
    serviceOfferingService =
        new ServiceOfferingService(serviceRepository, new ServiceOfferingMapper());
  }

  private static ServiceOfferingRequest haircut(Boolean active) {
    return new ServiceOfferingRequest(
        " Haircut ", "Wash and cut", 45, new BigDecimal("30.00"), active);
  }

  @Test
  void shouldCreateActiveServiceWithTrimmedName_whenActiveIsOmitted() {
    // given
    when(serviceRepository.existsByNameIgnoreCase("Haircut")).thenReturn(false);
    when(serviceRepository.saveAndFlush(any(ServiceOffering.class)))
        .thenAnswer(call -> call.getArgument(0));

    // when
    var response = serviceOfferingService.create(haircut(null));

    // then
    assertThat(response.name()).isEqualTo("Haircut");
    assertThat(response.durationMinutes()).isEqualTo(45);
    assertThat(response.active()).isTrue();
  }

  @Test
  void shouldCreateInactiveService_whenRequested() {
    // given
    when(serviceRepository.saveAndFlush(any(ServiceOffering.class)))
        .thenAnswer(call -> call.getArgument(0));

    // when
    var response = serviceOfferingService.create(haircut(false));

    // then
    assertThat(response.active()).isFalse();
  }

  @Test
  void shouldRejectCreate_whenNameIsTakenIgnoringCase() {
    // given
    when(serviceRepository.existsByNameIgnoreCase("Haircut")).thenReturn(true);

    // when / then
    assertThatThrownBy(() -> serviceOfferingService.create(haircut(true)))
        .isInstanceOf(ConflictException.class)
        .hasMessageContaining("Haircut");
    verify(serviceRepository, never()).saveAndFlush(any());
  }

  @Test
  void shouldReportConflict_whenConcurrentCreateWinsUniqueIndex() {
    // given
    when(serviceRepository.saveAndFlush(any(ServiceOffering.class)))
        .thenThrow(constraintViolation("uq_service_offerings_name"));

    // when / then
    assertThatThrownBy(() -> serviceOfferingService.create(haircut(true)))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void shouldUpdateAllFields_whenNameIsFree() {
    // given
    var existing = new ServiceOffering("Cut", null, 30, new BigDecimal("20.00"));
    when(serviceRepository.findById(7L)).thenReturn(Optional.of(existing));
    when(serviceRepository.existsByNameIgnoreCaseAndIdNot("Haircut", 7L)).thenReturn(false);
    when(serviceRepository.saveAndFlush(existing)).thenReturn(existing);

    // when
    var response = serviceOfferingService.update(7L, haircut(false));

    // then
    assertThat(response.name()).isEqualTo("Haircut");
    assertThat(response.price()).isEqualByComparingTo("30.00");
    assertThat(response.active()).isFalse();
  }

  @Test
  void shouldRejectUpdate_whenAnotherServiceHasTheName() {
    // given
    var existing = new ServiceOffering("Cut", null, 30, new BigDecimal("20.00"));
    when(serviceRepository.findById(7L)).thenReturn(Optional.of(existing));
    when(serviceRepository.existsByNameIgnoreCaseAndIdNot("Haircut", 7L)).thenReturn(true);

    // when / then
    assertThatThrownBy(() -> serviceOfferingService.update(7L, haircut(true)))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void shouldDeactivateInsteadOfDeleting() {
    // given
    var existing = new ServiceOffering("Haircut", null, 45, new BigDecimal("30.00"));
    when(serviceRepository.findById(7L)).thenReturn(Optional.of(existing));

    // when
    serviceOfferingService.deactivate(7L);

    // then
    assertThat(existing.isActive()).isFalse();
    verify(serviceRepository, never()).delete(any());
  }

  @Test
  void shouldThrowNotFound_whenServiceDoesNotExist() {
    // given
    when(serviceRepository.findById(99L)).thenReturn(Optional.empty());

    // when / then
    assertThatThrownBy(() -> serviceOfferingService.get(99L, true))
        .isInstanceOf(ResourceNotFoundException.class)
        .hasMessage("Service 99 not found");
  }

  @Test
  void shouldRejectSortingByUndocumentedField() {
    // given
    var pageable = PageRequest.of(0, 20, Sort.by("createdAt"));

    // when / then
    assertThatThrownBy(() -> serviceOfferingService.list(false, pageable))
        .isInstanceOf(InvalidRequestException.class)
        .hasMessage("Cannot sort by 'createdAt'. Allowed fields: durationMinutes, id, name, price");
  }

  @Test
  void shouldHideInactiveService_fromNonAdmins() {
    // given
    var retired = new ServiceOffering("Perm", null, 90, new BigDecimal("50.00"));
    retired.deactivate();
    when(serviceRepository.findById(3L)).thenReturn(Optional.of(retired));

    // when / then
    assertThatThrownBy(() -> serviceOfferingService.get(3L, false))
        .isInstanceOf(ResourceNotFoundException.class);
    assertThat(serviceOfferingService.get(3L, true).active()).isFalse();
  }

  @Test
  void shouldKeepServiceInactive_whenUpdateOmitsActiveFlag() {
    // given
    var retired = new ServiceOffering("Haircut", null, 45, new BigDecimal("30.00"));
    retired.deactivate();
    when(serviceRepository.findById(7L)).thenReturn(Optional.of(retired));
    when(serviceRepository.saveAndFlush(retired)).thenReturn(retired);

    // when
    var response = serviceOfferingService.update(7L, haircut(null));

    // then
    assertThat(response.active()).isFalse();
  }
}
