package dev.radut.booking.repository;

import dev.radut.booking.domain.StaffMember;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffMemberRepository extends JpaRepository<StaffMember, Long> {

  Page<StaffMember> findByActiveTrue(Pageable pageable);

  /** Active staff with their user and services, for matching names in assistant requests. */
  @EntityGraph(attributePaths = {"user", "services"})
  List<StaffMember> findByActiveTrueOrderByIdAsc();

  /** Loads the services and working hours in the same query, for slot calculation. */
  @EntityGraph(attributePaths = {"services", "workingHours"})
  Optional<StaffMember> findWithScheduleById(long id);

  Optional<StaffMember> findByUserId(long userId);
}
