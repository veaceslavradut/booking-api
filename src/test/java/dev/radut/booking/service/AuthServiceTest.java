package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.sql.SQLException;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

  private static final String DUMMY_HASH = "{bcrypt}dummy";

  @Mock private UserRepository userRepository;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private TokenService tokenService;

  private AuthService authService;

  @BeforeEach
  void setUp() {
    when(passwordEncoder.encode("timing-attack-dummy-password")).thenReturn(DUMMY_HASH);
    authService = new AuthService(userRepository, passwordEncoder, tokenService, new UserMapper());
  }

  @Test
  void shouldCreateCustomerWithNormalizedEmailAndHashedPassword_whenRegistering() {
    // given
    var request = new RegisterRequest("  Jane.Doe@Example.COM ", "S3cure-pass", " Jane Doe ");
    when(userRepository.existsByEmail("jane.doe@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cure-pass")).thenReturn("{bcrypt}hash");
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

    // when
    UserResponse response = authService.register(request);

    // then
    var saved = ArgumentCaptor.forClass(User.class);
    verify(userRepository).saveAndFlush(saved.capture());
    assertThat(saved.getValue().getEmail()).isEqualTo("jane.doe@example.com");
    assertThat(saved.getValue().getPasswordHash()).isEqualTo("{bcrypt}hash");
    assertThat(saved.getValue().getFullName()).isEqualTo("Jane Doe");
    assertThat(saved.getValue().getRole()).isEqualTo(Role.CUSTOMER);
    assertThat(response.email()).isEqualTo("jane.doe@example.com");
    assertThat(response.role()).isEqualTo(Role.CUSTOMER);
  }

  @Test
  void shouldRejectRegistration_whenEmailAlreadyExists() {
    // given
    var request = new RegisterRequest("JANE@example.com", "S3cure-pass", "Jane Doe");
    when(userRepository.existsByEmail("jane@example.com")).thenReturn(true);

    // when / then
    assertThatThrownBy(() -> authService.register(request))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
    verify(userRepository, never()).saveAndFlush(any());
  }

  @Test
  void shouldRejectRegistration_whenConcurrentRequestWinsUniqueConstraint() {
    // given
    var request = new RegisterRequest("jane@example.com", "S3cure-pass", "Jane Doe");
    when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cure-pass")).thenReturn("{bcrypt}hash");
    when(userRepository.saveAndFlush(any(User.class)))
        .thenThrow(constraintViolation("uq_users_email"));

    // when / then
    assertThatThrownBy(() -> authService.register(request))
        .isInstanceOf(EmailAlreadyRegisteredException.class)
        .hasCauseInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void shouldRethrowIntegrityViolation_whenAnotherConstraintFails() {
    // given
    var request = new RegisterRequest("jane@example.com", "S3cure-pass", "Jane Doe");
    when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cure-pass")).thenReturn("{bcrypt}hash");
    when(userRepository.saveAndFlush(any(User.class)))
        .thenThrow(constraintViolation("ck_users_email_lower_case"));

    // when / then
    assertThatThrownBy(() -> authService.register(request))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private static DataIntegrityViolationException constraintViolation(String constraintName) {
    return new DataIntegrityViolationException(
        "could not execute statement",
        new ConstraintViolationException(
            "violation", new SQLException("duplicate"), constraintName));
  }

  @Test
  void shouldIssueToken_whenCredentialsAreValid() {
    // given
    var user = new User("jane@example.com", "{bcrypt}hash", "Jane Doe", Role.CUSTOMER);
    var token = AuthResponse.bearer("jwt", 3600);
    when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
    when(passwordEncoder.matches("S3cure-pass", "{bcrypt}hash")).thenReturn(true);
    when(tokenService.issueToken(user)).thenReturn(token);

    // when
    AuthResponse response = authService.login(new LoginRequest("Jane@Example.com", "S3cure-pass"));

    // then
    assertThat(response).isEqualTo(token);
  }

  @Test
  void shouldRejectLogin_whenPasswordIsWrong() {
    // given
    var user = new User("jane@example.com", "{bcrypt}hash", "Jane Doe", Role.CUSTOMER);
    when(userRepository.findByEmail("jane@example.com")).thenReturn(Optional.of(user));
    when(passwordEncoder.matches("wrong-pass", "{bcrypt}hash")).thenReturn(false);

    // when / then
    assertThatThrownBy(() -> authService.login(new LoginRequest("jane@example.com", "wrong-pass")))
        .isInstanceOf(InvalidCredentialsException.class);
    verify(tokenService, never()).issueToken(any());
  }

  @Test
  void shouldStillCheckPasswordAgainstDummyHash_whenEmailIsUnknown() {
    // given
    when(userRepository.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

    // when / then
    assertThatThrownBy(() -> authService.login(new LoginRequest("ghost@example.com", "whatever")))
        .isInstanceOf(InvalidCredentialsException.class);
    verify(passwordEncoder).matches(anyString(), eq(DUMMY_HASH));
    verify(tokenService, never()).issueToken(any());
  }
}
