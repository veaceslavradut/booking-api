package dev.radut.booking.mapper;

import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.dto.ServiceOfferingResponse;
import org.springframework.stereotype.Component;

@Component
public class ServiceOfferingMapper {

  public ServiceOfferingResponse toResponse(ServiceOffering service) {
    return new ServiceOfferingResponse(
        service.getId(),
        service.getName(),
        service.getDescription(),
        service.getDurationMinutes(),
        service.getPrice(),
        service.isActive());
  }
}
