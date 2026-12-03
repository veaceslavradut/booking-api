package dev.radut.booking.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Stateless JWT security. Public endpoints are listed explicitly; everything else needs a valid
 * bearer token, and role checks live next to the endpoints as {@code @PreAuthorize}.
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

  private static final String[] PUBLIC_DOCS = {
    "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**"
  };

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http, ProblemDetailSecurityHandler problemDetailSecurityHandler) {
    return http.csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login")
                    .permitAll()
                    // Stripe authenticates itself with the Stripe-Signature header instead.
                    .requestMatchers(HttpMethod.POST, "/api/payments/webhook")
                    .permitAll()
                    // Pages Stripe Checkout redirects the customer's browser to.
                    .requestMatchers(
                        HttpMethod.GET, "/payment/success.html", "/payment/cancelled.html")
                    .permitAll()
                    // The catalog is public so customers can browse before signing in.
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/services",
                        "/api/services/{id}",
                        "/api/staff",
                        "/api/staff/{id}",
                        "/api/availability")
                    .permitAll()
                    .requestMatchers("/actuator/health/**", "/actuator/info")
                    .permitAll()
                    .requestMatchers(PUBLIC_DOCS)
                    .permitAll()
                    // Error dispatches carry the status of the original request (e.g. 404).
                    .requestMatchers("/error")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        // Both places are needed: the resource server handles invalid or expired tokens,
        // exceptionHandling handles requests that carry no token at all.
        .oauth2ResourceServer(
            oauth2 ->
                oauth2
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                    .authenticationEntryPoint(problemDetailSecurityHandler)
                    .accessDeniedHandler(problemDetailSecurityHandler))
        .exceptionHandling(
            exceptions ->
                exceptions
                    .authenticationEntryPoint(problemDetailSecurityHandler)
                    .accessDeniedHandler(problemDetailSecurityHandler))
        .build();
  }

  /** Maps the {@code roles} claim (e.g. {@code ["ADMIN"]}) to {@code ROLE_ADMIN} authorities. */
  private static JwtAuthenticationConverter jwtAuthenticationConverter() {
    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName(JwtClaims.ROLES);
    authorities.setAuthorityPrefix("ROLE_");

    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return converter;
  }

  /** BCrypt today, with the {@code {id}} prefix so the algorithm can be upgraded later. */
  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }
}
