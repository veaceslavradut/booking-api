package dev.radut.booking.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import dev.radut.booking.config.JwtProperties;
import dev.radut.booking.domain.Role;
import dev.radut.booking.domain.User;
import dev.radut.booking.dto.AuthResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class TokenServiceTest {

  private static final SecretKey KEY =
      new SecretKeySpec(
          "test-secret-that-is-at-least-32-bytes".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
  private static final JwtProperties PROPERTIES =
      new JwtProperties(null, false, Duration.ofMinutes(30), "booking-api");

  private final NimbusJwtDecoder decoder = decoder();

  private static NimbusJwtDecoder decoder() {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(KEY).macAlgorithm(MacAlgorithm.HS256).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("booking-api"));
    return decoder;
  }

  private TokenService tokenServiceAt(Instant now) {
    return new TokenService(
        new NimbusJwtEncoder(new ImmutableSecret<>(KEY)),
        PROPERTIES,
        Clock.fixed(now, ZoneOffset.UTC));
  }

  private static User admin() {
    var user = new User("admin@example.com", "{bcrypt}hash", "Admin", Role.ADMIN);
    ReflectionTestUtils.setField(user, "id", 42L);
    return user;
  }

  @Test
  void shouldIssueSignedTokenWithSubjectRolesAndExpiry() {
    // given
    Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    // when
    AuthResponse response = tokenServiceAt(now).issueToken(admin());
    Jwt jwt = decoder.decode(response.accessToken());

    // then
    assertThat(response.tokenType()).isEqualTo("Bearer");
    assertThat(response.expiresIn()).isEqualTo(1800);
    assertThat(jwt.getSubject()).isEqualTo("42");
    assertThat(jwt.getClaimAsStringList("roles")).containsExactly("ADMIN");
    assertThat(jwt.getIssuedAt()).isEqualTo(now);
    assertThat(jwt.getExpiresAt()).isEqualTo(now.plus(Duration.ofMinutes(30)));
  }

  @Test
  void shouldProduceTokenRejectedByDecoder_whenExpired() {
    // given
    Instant twoHoursAgo = Instant.now().minus(Duration.ofHours(2));

    // when
    String token = tokenServiceAt(twoHoursAgo).issueToken(admin()).accessToken();

    // then
    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtValidationException.class);
  }
}
