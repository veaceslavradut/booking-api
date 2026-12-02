package dev.radut.booking.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Security errors happen in the filter chain, before any controller runs, so the
 * {@code @RestControllerAdvice} would never see them. This handler forwards them to Spring MVC
 * exception resolution, which makes 401 and 403 responses ProblemDetail JSON like every other
 * error.
 */
@Component
public class ProblemDetailSecurityHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

  private final HandlerExceptionResolver resolver;

  public ProblemDetailSecurityHandler(
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
    this.resolver = resolver;
  }

  @Override
  public void commence(
      HttpServletRequest request,
      HttpServletResponse response,
      AuthenticationException authException)
      throws IOException {
    resolve(request, response, authException, HttpServletResponse.SC_UNAUTHORIZED);
  }

  @Override
  public void handle(
      HttpServletRequest request,
      HttpServletResponse response,
      AccessDeniedException accessDeniedException)
      throws IOException {
    resolve(request, response, accessDeniedException, HttpServletResponse.SC_FORBIDDEN);
  }

  private void resolve(
      HttpServletRequest request, HttpServletResponse response, Exception ex, int fallbackStatus)
      throws IOException {
    if (resolver.resolveException(request, response, null, ex) == null) {
      response.sendError(fallbackStatus);
    }
  }
}
