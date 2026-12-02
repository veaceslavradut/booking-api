package dev.radut.booking.mapper;

import dev.radut.booking.domain.ServiceOffering;
import dev.radut.booking.domain.StaffMember;
import dev.radut.booking.domain.WorkingHours;
import dev.radut.booking.dto.StaffResponse;
import dev.radut.booking.dto.StaffResponse.ServiceSummary;
import dev.radut.booking.dto.WorkingHoursResponse;
import java.util.Comparator;
import org.springframework.stereotype.Component;

@Component
public class StaffMapper {

  /**
   * Lists only services that can be booked (a service may be retired after it was assigned).
   * Services are sorted by name and hours by weekday, so responses are stable.
   */
  public StaffResponse toResponse(StaffMember staff) {
    return new StaffResponse(
        staff.getId(),
        staff.getUser().getFullName(),
        staff.isActive(),
        staff.getServices().stream()
            .filter(ServiceOffering::isActive)
            .sorted(Comparator.comparing(ServiceOffering::getName))
            .map(s -> new ServiceSummary(s.getId(), s.getName(), s.getDurationMinutes()))
            .toList(),
        staff.getWorkingHours().stream()
            .sorted(Comparator.comparing(WorkingHours::getDayOfWeek))
            .map(h -> new WorkingHoursResponse(h.getDayOfWeek(), h.getStartTime(), h.getEndTime()))
            .toList());
  }
}
