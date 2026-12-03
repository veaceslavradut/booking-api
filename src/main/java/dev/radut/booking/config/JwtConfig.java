package dev.radut.booking.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Signs and verifies access tokens with a shared HMAC-SHA256 key. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({JwtProperties.class, AuthProperties.class})
public class JwtConfig {

  /** HS256 needs a key of at least 256 bits. */
  static final int MIN_SECRET_BYTES = 32;

  private static final Logger LOG = LoggerFactory.getLogger(JwtConfig.class);
  private static final String HMAC_SHA256 = "HmacSHA256";

  @Bean
  SecretKey jwtSigningKey(JwtProperties properties) {
    return signingKey(properties.secret(), properties.allowRandomSecret());
  }

  @Bean
  JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
  }

  @Bean
  JwtDecoder jwtDecoder(SecretKey jwtSigningKey, JwtProperties properties) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
    return decoder;
  }

  static SecretKey signingKey(String secret, boolean allowRandomSecret) {
    if (secret == null || secret.isBlank()) {
      if (!allowRandomSecret) {
        throw new IllegalStateException(
            "JWT_SECRET is not set. Set it, or use the demo profile for a random key.");
      }
      LOG.warn(
          "JWT_SECRET is not set: using a random signing key. Tokens become invalid on restart.");
      byte[] randomKey = new byte[MIN_SECRET_BYTES];
      new SecureRandom().nextBytes(randomKey);
      return new SecretKeySpec(randomKey, HMAC_SHA256);
    }
    byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
    if (keyBytes.length < MIN_SECRET_BYTES) {
      throw new IllegalStateException(
          "JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes long");
    }
    return new SecretKeySpec(keyBytes, HMAC_SHA256);
  }
}
