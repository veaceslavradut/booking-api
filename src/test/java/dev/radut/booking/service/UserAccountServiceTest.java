package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.User;
import dev.radut.booking.exception.EmailAlreadyRegisteredException;
import dev.radut.booking.repository.UserRepository;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UserAccountServiceTest {

  @Mock private UserRepository userRepository;
  @Mock private PasswordEncoder passwordEncoder;
  @InjectMocks private UserAccountService userAccountService;

  @Test
  void shouldCreateAccountWithNormalizedEmailAndHashedPassword() {
    // given
    when(userRepository.existsByEmail("jane.doe@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cure-pass")).thenReturn("{bcrypt}hash");
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

    // when
    User user =
        userAccountService.createAccount(
            "  Jane.Doe@Example.COM ", "S3cure-pass", " Jane Doe ", Role.STAFF);

    // then
    assertThat(user.getEmail()).isEqualTo("jane.doe@example.com");
    assertThat(user.getPasswordHash()).isEqualTo("{bcrypt}hash");
    assertThat(user.getFullName()).isEqualTo("Jane Doe");
    assertThat(user.getRole()).isEqualTo(Role.STAFF);
  }

  @Test
  void shouldRejectAccount_whenEmailAlreadyExists() {
    // given
    when(userRepository.existsByEmail("jane@example.com")).thenReturn(true);

    // when / then
    assertThatThrownBy(
            () ->
                userAccountService.createAccount(
                    "JANE@example.com", "S3cure-pass", "Jane", Role.CUSTOMER))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
    verify(userRepository, never()).saveAndFlush(any());
  }

  @Test
  void shouldRejectAccount_whenConcurrentRequestWinsUniqueConstraint() {
    // given
    when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cure-pass")).thenReturn("{bcrypt}hash");
    when(userRepository.saveAndFlush(any(User.class)))
        .thenThrow(constraintViolation("uq_users_email"));

    // when / then
    assertThatThrownBy(
            () ->
                userAccountService.createAccount(
                    "jane@example.com", "S3cure-pass", "Jane", Role.CUSTOMER))
        .isInstanceOf(EmailAlreadyRegisteredException.class)
        .hasCauseInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void shouldRethrowIntegrityViolation_whenAnotherConstraintFails() {
    // given
    when(userRepository.existsByEmail("jane@example.com")).thenReturn(false);
    when(passwordEncoder.encode("S3cure-pass")).thenReturn("{bcrypt}hash");
    when(userRepository.saveAndFlush(any(User.class)))
        .thenThrow(constraintViolation("ck_users_email_lower_case"));

    // when / then
    assertThatThrownBy(
            () ->
                userAccountService.createAccount(
                    "jane@example.com", "S3cure-pass", "Jane", Role.CUSTOMER))
        .isExactlyInstanceOf(DataIntegrityViolationException.class);
  }

  static DataIntegrityViolationException constraintViolation(String constraintName) {
    return new DataIntegrityViolationException(
        "could not execute statement",
        new ConstraintViolationException(
            "violation", new SQLException("constraint violated"), constraintName));
  }
}
