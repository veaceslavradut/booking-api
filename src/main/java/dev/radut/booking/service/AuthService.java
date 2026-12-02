package dev.radut.booking.service;

import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.AuthResponse;
import dev.radut.booking.dto.LoginRequest;
import dev.radut.booking.dto.RegisterRequest;
import dev.radut.booking.dto.UserResponse;
import dev.radut.booking.exception.InvalidCredentialsException;
import dev.radut.booking.mapper.UserMapper;
import dev.radut.booking.repository.UserRepository;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Customer self-registration and password login. */
@Service
public class AuthService {

  private final UserAccountService userAccountService;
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
      UserAccountService userAccountService,
      UserRepository userRepository,
      PasswordEncoder passwordEncoder,
      TokenService tokenService,
      UserMapper userMapper) {
    this.userAccountService = userAccountService;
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
    User user =
        userAccountService.createAccount(
            request.email(), request.password(), request.fullName(), Role.CUSTOMER);
    return userMapper.toResponse(user);
  }

  /**
   * Not transactional for the same reason as {@link #register}: BCrypt takes around 100 ms. The
   * single repository call runs in its own read-only transaction.
   */
  public AuthResponse login(LoginRequest request) {
    Optional<User> user =
        userRepository.findByEmail(UserAccountService.normalizeEmail(request.email()));
    String passwordHash = user.map(User::getPasswordHash).orElse(dummyPasswordHash);
    boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);
    if (user.isEmpty() || !passwordMatches) {
      throw new InvalidCredentialsException();
    }
    return tokenService.issueToken(user.get());
  }
}
