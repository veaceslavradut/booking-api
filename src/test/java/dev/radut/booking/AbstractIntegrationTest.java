package dev.radut.booking;

import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.User;
import dev.radut.booking.repository.UserRepository;
import dev.radut.booking.service.TokenService;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/**
 * Base for API tests against a real PostgreSQL. All subclasses share one Spring context and one
 * container; every test starts from empty tables.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class AbstractIntegrationTest {

  @Autowired protected MockMvcTester mvc;
  @Autowired protected UserRepository userRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private TokenService tokenService;
  @Autowired private JdbcTemplate jdbcTemplate;

  @AfterEach
  void cleanDatabase() {
    jdbcTemplate.execute("TRUNCATE users, service_offerings RESTART IDENTITY CASCADE");
  }

  protected User saveUser(String email, String password, Role role) {
    return userRepository.save(
        new User(email, passwordEncoder.encode(password), "Test User", role));
  }

  /** Issues a token directly, for tests that are not about the login endpoint itself. */
  protected String tokenFor(User user) {
    return tokenService.issueToken(user).accessToken();
  }

  protected String adminToken() {
    return tokenFor(saveUser("admin@example.com", "Admin-pass", Role.ADMIN));
  }

  protected String customerToken() {
    return tokenFor(saveUser("customer@example.com", "Customer-pass", Role.CUSTOMER));
  }

  protected static String bearer(String token) {
    return "Bearer " + token;
  }
}
