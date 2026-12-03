package dev.radut.booking.repository;

import dev.radut.booking.domain.ServiceOffering;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServiceOfferingRepository extends JpaRepository<ServiceOffering, Long> {

  Page<ServiceOffering> findByActiveTrue(Pageable pageable);

  List<ServiceOffering> findByActiveTrueOrderByNameAsc();

  boolean existsByNameIgnoreCase(String name);

  boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
