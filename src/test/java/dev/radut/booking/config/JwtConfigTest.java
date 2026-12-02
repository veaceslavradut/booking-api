package dev.radut.booking.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class JwtConfigTest {

  @Test
  void shouldUseConfiguredSecret_whenLongEnough() {
    // given
    String secret = "a".repeat(JwtConfig.MIN_SECRET_BYTES);

    // when
    SecretKey key = JwtConfig.signingKey(secret, false);

    // then
    assertThat(key.getEncoded()).isEqualTo(secret.getBytes(StandardCharsets.UTF_8));
    assertThat(key.getAlgorithm()).isEqualTo("HmacSHA256");
  }

  @Test
  void shouldGenerateRandomKey_whenSecretIsBlankAndRandomKeyIsAllowed() {
    // when
    SecretKey first = JwtConfig.signingKey("  ", true);
    SecretKey second = JwtConfig.signingKey(null, true);

    // then
    assertThat(first.getEncoded()).hasSize(JwtConfig.MIN_SECRET_BYTES);
    assertThat(first.getEncoded()).isNotEqualTo(second.getEncoded());
  }

  @Test
  void shouldFailFast_whenSecretIsMissingAndRandomKeyIsNotAllowed() {
    assertThatThrownBy(() -> JwtConfig.signingKey("", false))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("JWT_SECRET is not set");
  }

  @Test
  void shouldFailFast_whenSecretIsTooShort() {
    assertThatThrownBy(() -> JwtConfig.signingKey("too-short", true))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("at least 32 bytes");
  }
}
