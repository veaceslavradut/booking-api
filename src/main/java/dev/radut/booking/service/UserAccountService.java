package dev.radut.booking.service;

import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.User;
import dev.radut.booking.exception.EmailAlreadyRegisteredException;
import dev.radut.booking.repository.UserRepository;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Creates login accounts; shared by customer self-registration and staff onboarding. */
@Service
public class UserAccountService {

  private static final String UNIQUE_EMAIL_CONSTRAINT = "uq_users_email";

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;

  public UserAccountService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
    this.userRepository = userRepository;
    this.passwordEncoder = passwordEncoder;
  }

  /**
   * Creates an account with a normalized email and a hashed password. Joins the caller's
   * transaction if there is one.
   *
   * @throws EmailAlreadyRegisteredException if the email is taken, including when a concurrent
   *     request wins the race and the unique constraint rejects this insert
   */
  public User createAccount(String email, String rawPassword, String fullName, Role role) {
    String normalizedEmail = normalizeEmail(email);
    if (userRepository.existsByEmail(normalizedEmail)) {
      throw new EmailAlreadyRegisteredException();
    }
    User user =
        new User(normalizedEmail, passwordEncoder.encode(rawPassword), fullName.strip(), role);
    try {
      return userRepository.saveAndFlush(user);
    } catch (DataIntegrityViolationException e) {
      if (ConstraintViolations.violates(e, UNIQUE_EMAIL_CONSTRAINT)) {
        throw new EmailAlreadyRegisteredException(e);
      }
      throw e;
    }
  }

  public static String normalizeEmail(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }
}
