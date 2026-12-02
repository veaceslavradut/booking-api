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
import dev.radut.booking.exception.InvalidCredentialsException;
import dev.radut.booking.mapper.UserMapper;
import dev.radut.booking.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

  private static final String DUMMY_HASH = "{bcrypt}dummy";

  @Mock private UserAccountService userAccountService;
  @Mock private UserRepository userRepository;
  @Mock private PasswordEncoder passwordEncoder;
  @Mock private TokenService tokenService;

  private AuthService authService;

  @BeforeEach
  void setUp() {
    when(passwordEncoder.encode("timing-attack-dummy-password")).thenReturn(DUMMY_HASH);
    authService =
        new AuthService(
            userAccountService, userRepository, passwordEncoder, tokenService, new UserMapper());
  }

  @Test
  void shouldAlwaysRegisterCustomers() {
    // given
    var request = new RegisterRequest("jane@example.com", "S3cure-pass", "Jane Doe");
    when(userAccountService.createAccount(
            "jane@example.com", "S3cure-pass", "Jane Doe", Role.CUSTOMER))
        .thenReturn(new User("jane@example.com", "{bcrypt}hash", "Jane Doe", Role.CUSTOMER));

    // when
    var response = authService.register(request);

    // then
    assertThat(response.role()).isEqualTo(Role.CUSTOMER);
    assertThat(response.email()).isEqualTo("jane@example.com");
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
