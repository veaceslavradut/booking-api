package dev.radut.booking.service;

import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.AuthResponse;
import dev.radut.booking.dto.LoginRequest;
import dev.radut.booking.dto.RegisterRequest;
import dev.radut.booking.dto.UserResponse;
import dev.radut.booking.exception.EmailAlreadyRegisteredException;
import dev.radut.booking.exception.InvalidCredentialsException;
import dev.radut.booking.mapper.UserMapper;
import dev.radut.booking.repository.UserRepository;
import java.util.Locale;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Customer self-registration and password login. */
@Service
public class AuthService {

  private static final String UNIQUE_EMAIL_CONSTRAINT = "uq_users_email";

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;
  private final TokenService tokenService;
  private final UserMapper userMapper;

  /**
   * Compared against when the email is unknown, so a failed login takes the same time whether or
   * not the account exists and response timing does not reveal registered emails.
   */
  private final String dummyPasswordHash;

  public AuthService(
      UserRepository userRepository,
      PasswordEncoder passwordEncoder,
      TokenService tokenService,
      UserMapper userMapper) {
    this.userRepository = userRepository;
    this.passwordEncoder = passwordEncoder;
    this.tokenService = tokenService;
    this.userMapper = userMapper;
    this.dummyPasswordHash = passwordEncoder.encode("timing-attack-dummy-password");
  }

  /**
   * Creates a {@link Role#CUSTOMER} account. Staff and admins are created by an admin.
   *
   * <p>A duplicate email is reported as 409, so registration does reveal whether an email is in
   * use. That is the usual trade-off for a sign-up form; login does not reveal it.
   *
   * <p>Not wrapped in one transaction: hashing is slow and must not hold a pooled connection, and
   * the unique constraint on the email, not the existence check, is what guarantees correctness.
   */
  public UserResponse register(RegisterRequest request) {
    String email = normalizeEmail(request.email());
    if (userRepository.existsByEmail(email)) {
      throw new EmailAlreadyRegisteredException();
    }
    User user =
        new User(
            email,
            passwordEncoder.encode(request.password()),
            request.fullName().strip(),
            Role.CUSTOMER);
    try {
      return userMapper.toResponse(userRepository.saveAndFlush(user));
    } catch (DataIntegrityViolationException e) {
      // Two concurrent registrations with the same email: the unique constraint decides.
      if (isUniqueEmailViolation(e)) {
        throw new EmailAlreadyRegisteredException(e);
      }
      throw e;
    }
  }

  /**
   * Not transactional for the same reason as {@link #register}: BCrypt takes around 100 ms. The
   * single repository call runs in its own read-only transaction.
   */
  public AuthResponse login(LoginRequest request) {
    Optional<User> user = userRepository.findByEmail(normalizeEmail(request.email()));
    String passwordHash = user.map(User::getPasswordHash).orElse(dummyPasswordHash);
    boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);
    if (user.isEmpty() || !passwordMatches) {
      throw new InvalidCredentialsException();
    }
    return tokenService.issueToken(user.get());
  }

  private static boolean isUniqueEmailViolation(DataIntegrityViolationException e) {
    return e.getCause() instanceof ConstraintViolationException violation
        && UNIQUE_EMAIL_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
  }

  static String normalizeEmail(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }
}
