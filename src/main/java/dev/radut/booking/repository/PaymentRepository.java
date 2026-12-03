package dev.radut.booking.repository;

import dev.radut.booking.domain.Payment;
import dev.radut.booking.domain.PaymentProvider;
import dev.radut.booking.domain.PaymentStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

  @EntityGraph(attributePaths = {"booking", "booking.customer"})
  Optional<Payment> findByProviderAndProviderSessionId(
      PaymentProvider provider, String providerSessionId);

  List<Payment> findByBookingIdAndStatusOrderByIdDesc(long bookingId, PaymentStatus status);
}
