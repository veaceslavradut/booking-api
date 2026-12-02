package dev.radut.booking.repository;

import dev.radut.booking.domain.StaffMember;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffMemberRepository extends JpaRepository<StaffMember, Long> {

  Page<StaffMember> findByActiveTrue(Pageable pageable);
}
