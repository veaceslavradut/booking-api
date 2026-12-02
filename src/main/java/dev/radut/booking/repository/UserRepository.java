package dev.radut.booking.repository;

import dev.radut.booking.domain.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

  /** Looks up a user by an already normalized (lower-case) email. */
  Optional<User> findByEmail(String email);

  boolean existsByEmail(String email);
}
