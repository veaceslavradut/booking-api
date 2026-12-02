package dev.radut.booking.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import dev.radut.booking.TestcontainersConfiguration;
import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.User;
import dev.radut.booking.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthIntegrationTest {

  @Autowired private MockMvcTester mvc;
  @Autowired private UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;

  @AfterEach
  void cleanUp() {
    userRepository.deleteAll();
  }

  @Test
  void shouldRegisterCustomer_andLoginWithTheSameCredentials() {
    // when
    MvcTestResult registered =
        register(
            "{\"email\":\"Jane@Example.com\",\"password\":\"S3cure-pass\",\"fullName\":\"Jane\"}");

    // then
    assertThat(registered).hasStatus(HttpStatus.CREATED);
    assertThat(registered).bodyJson().extractingPath("$.email").isEqualTo("jane@example.com");
    assertThat(registered).bodyJson().extractingPath("$.role").isEqualTo("CUSTOMER");
    assertThat(registered).bodyJson().extractingPath("$.id").isNotNull();
    assertThat(registered.getResponse().getContentAsByteArray())
        .asString()
        .doesNotContain("password");

    // when
    MvcTestResult login = login("jane@example.com", "S3cure-pass");

    // then
    assertThat(login).hasStatusOk();
    assertThat(login).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
    assertThat(login).bodyJson().extractingPath("$.expiresIn").isEqualTo(3600);
  }

  @Test
  void shouldReturnConflict_whenEmailIsAlreadyRegistered() {
    // given
    saveUser("jane@example.com", "S3cure-pass", Role.CUSTOMER);

    // when
    MvcTestResult response =
        register(
            "{\"email\":\"JANE@example.com\",\"password\":\"S3cure-pass\",\"fullName\":\"J\"}");

    // then
    assertThat(response).hasStatus(HttpStatus.CONFLICT);
    assertThat(response).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("An account with this email already exists");
  }

  @Test
  void shouldReturnFieldErrors_whenRegistrationIsInvalid() {
    // when
    MvcTestResult response =
        register("{\"email\":\"not-an-email\",\"password\":\"short\",\"fullName\":\"\"}");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(response).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(response).bodyJson().hasPath("$.errors.email");
    assertThat(response).bodyJson().hasPath("$.errors.password");
    assertThat(response).bodyJson().hasPath("$.errors.fullName");
  }

  @Test
  void shouldIgnoreRoleInRequestBody_whenRegistering() {
    // when
    MvcTestResult response =
        register(
            """
            {"email":"mallory@example.com","password":"S3cure-pass","fullName":"M",\
            "role":"ADMIN"}""");

    // then
    assertThat(response).hasStatus(HttpStatus.CREATED);
    assertThat(response).bodyJson().extractingPath("$.role").isEqualTo("CUSTOMER");
  }

  @Test
  void shouldRejectPasswordLongerThan72Bytes_evenWhenShorterThan72Characters() {
    // given: 40 Cyrillic letters are 40 characters but 80 bytes in UTF-8
    String password = "п".repeat(40);

    // when
    MvcTestResult response =
        register(
            "{\"email\":\"ivan@example.com\",\"password\":\""
                + password
                + "\",\"fullName\":\"Ivan\"}");

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(response).bodyJson().hasPath("$.errors.password");
  }

  @Test
  void shouldAnswerUnknownEmailExactlyLikeWrongPassword() {
    // when
    MvcTestResult response = login("ghost@example.com", "S3cure-pass");

    // then
    assertThat(response).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(response).hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    assertThat(response)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("Invalid email or password");
  }

  @Test
  void shouldReturnNotFound_whenAccountWasDeletedAfterTokenWasIssued() {
    // given
    saveUser("jane@example.com", "S3cure-pass", Role.CUSTOMER);
    String token = tokenFor("jane@example.com", "S3cure-pass");
    userRepository.deleteAll();

    // when
    MvcTestResult response =
        mvc.get().uri("/api/users/me").header(HttpHeaders.AUTHORIZATION, bearer(token)).exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(response).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
  }

  @Test
  void shouldReturnUnauthorized_whenPasswordIsWrong() {
    // given
    saveUser("jane@example.com", "S3cure-pass", Role.CUSTOMER);

    // when
    MvcTestResult response = login("jane@example.com", "wrong-pass");

    // then
    assertThat(response).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.detail")
        .isEqualTo("Invalid email or password");
  }

  @Test
  void shouldReturnCurrentUser_whenTokenIsValid() {
    // given
    saveUser("jane@example.com", "S3cure-pass", Role.CUSTOMER);
    String token = tokenFor("jane@example.com", "S3cure-pass");

    // when
    MvcTestResult response =
        mvc.get().uri("/api/users/me").header(HttpHeaders.AUTHORIZATION, bearer(token)).exchange();

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.email").isEqualTo("jane@example.com");
  }

  @Test
  void shouldReturnProblemDetail_whenTokenIsMissing() {
    // when
    MvcTestResult response = mvc.get().uri("/api/users/me").exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(response).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(response).hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
  }

  @Test
  void shouldReturnProblemDetail_whenTokenIsTampered() {
    // given
    saveUser("jane@example.com", "S3cure-pass", Role.CUSTOMER);
    String token = tokenFor("jane@example.com", "S3cure-pass");
    String tampered = token.substring(0, token.length() - 4) + "AAAA";

    // when
    MvcTestResult response =
        mvc.get()
            .uri("/api/users/me")
            .header(HttpHeaders.AUTHORIZATION, bearer(tampered))
            .exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(response).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
  }

  @Test
  void shouldForbidUserList_whenCallerIsCustomer() {
    // given
    saveUser("jane@example.com", "S3cure-pass", Role.CUSTOMER);
    String token = tokenFor("jane@example.com", "S3cure-pass");

    // when
    MvcTestResult response =
        mvc.get().uri("/api/users").header(HttpHeaders.AUTHORIZATION, bearer(token)).exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.FORBIDDEN);
    assertThat(response).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
  }

  @Test
  void shouldListUsersPaged_whenCallerIsAdmin() {
    // given
    saveUser("admin@example.com", "Admin-pass", Role.ADMIN);
    saveUser("jane@example.com", "S3cure-pass", Role.CUSTOMER);
    String token = tokenFor("admin@example.com", "Admin-pass");

    // when
    MvcTestResult response =
        mvc.get()
            .uri("/api/users?size=1&sort=email")
            .header(HttpHeaders.AUTHORIZATION, bearer(token))
            .exchange();

    // then
    assertThat(response).hasStatusOk();
    assertThat(response).bodyJson().extractingPath("$.totalElements").isEqualTo(2);
    assertThat(response).bodyJson().extractingPath("$.totalPages").isEqualTo(2);
    assertThat(response)
        .bodyJson()
        .extractingPath("$.content[0].email")
        .isEqualTo("admin@example.com");
  }

  @Test
  void shouldReturnBadRequest_whenSortPropertyIsUnknown() {
    // given
    saveUser("admin@example.com", "Admin-pass", Role.ADMIN);
    String token = tokenFor("admin@example.com", "Admin-pass");

    // when
    MvcTestResult response =
        mvc.get()
            .uri("/api/users?sort=passwordHashX")
            .header(HttpHeaders.AUTHORIZATION, bearer(token))
            .exchange();

    // then
    assertThat(response).hasStatus(HttpStatus.BAD_REQUEST);
  }

  private MvcTestResult register(String json) {
    return mvc.post()
        .uri("/api/auth/register")
        .contentType(MediaType.APPLICATION_JSON)
        .content(json)
        .exchange();
  }

  private MvcTestResult login(String email, String password) {
    return mvc.post()
        .uri("/api/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")
        .exchange();
  }

  private String tokenFor(String email, String password) {
    MvcTestResult login = login(email, password);
    assertThat(login).hasStatusOk();
    return JsonPath.read(
        new String(login.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
        "$.accessToken");
  }

  private void saveUser(String email, String password, Role role) {
    userRepository.save(new User(email, passwordEncoder.encode(password), "Test User", role));
  }

  private static String bearer(String token) {
    return "Bearer " + token;
  }
}
