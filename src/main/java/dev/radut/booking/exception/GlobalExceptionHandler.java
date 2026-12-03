package dev.radut.booking.exception;

import dev.radut.booking.payment.InvalidWebhookException;
import dev.radut.booking.payment.PaymentProviderException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error into an RFC 7807 {@link ProblemDetail}. Spring MVC exceptions are handled by
 * the base class. Security exceptions raised in the filter chain are routed here as well (see
 * {@code ProblemDetailSecurityHandler}), so 401 and 403 responses share the same format.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);
  private static final AuthenticationTrustResolver TRUST_RESOLVER =
      new AuthenticationTrustResolverImpl();

  @ExceptionHandler(ResourceNotFoundException.class)
  ProblemDetail handleNotFound(ResourceNotFoundException ex) {
    return problem(HttpStatus.NOT_FOUND, ex.getMessage());
  }

  @ExceptionHandler(ConflictException.class)
  ProblemDetail handleConflict(ConflictException ex) {
    return problem(HttpStatus.CONFLICT, ex.getMessage());
  }

  @ExceptionHandler(TooManyRequestsException.class)
  ProblemDetail handleTooManyRequests(TooManyRequestsException ex) {
    return problem(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage());
  }

  @ExceptionHandler(InvalidRequestException.class)
  ProblemDetail handleInvalidRequest(InvalidRequestException ex) {
    return problem(HttpStatus.BAD_REQUEST, ex.getMessage());
  }

  @ExceptionHandler(InvalidWebhookException.class)
  ProblemDetail handleInvalidWebhook(InvalidWebhookException ex) {
    LOG.warn("Rejected webhook call: {}", ex.getMessage());
    return problem(HttpStatus.BAD_REQUEST, "Invalid webhook signature or payload");
  }

  @ExceptionHandler(PaymentProviderException.class)
  ProblemDetail handlePaymentProvider(PaymentProviderException ex) {
    LOG.error("Payment provider error", ex);
    return problem(
        HttpStatus.BAD_GATEWAY, "The payment provider is not available; please try again later");
  }

  @ExceptionHandler(InvalidCredentialsException.class)
  ResponseEntity<ProblemDetail> handleInvalidCredentials(InvalidCredentialsException ex) {
    return unauthorized(ex.getMessage());
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex) {
    LOG.debug("Authentication failed: {}", ex.getMessage());
    return unauthorized("A valid bearer token is required");
  }

  /**
   * Method security ({@code @PreAuthorize}) throws inside the controller, so the exception lands
   * here rather than in the security filter. An anonymous caller still needs a 401 challenge.
   */
  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex) {
    Authentication caller = SecurityContextHolder.getContext().getAuthentication();
    if (caller == null || TRUST_RESOLVER.isAnonymous(caller)) {
      return unauthorized("A valid bearer token is required");
    }
    return ResponseEntity.status(HttpStatus.FORBIDDEN)
        .body(problem(HttpStatus.FORBIDDEN, "You do not have permission to perform this action"));
  }

  @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
  ProblemDetail handleOptimisticLock(ObjectOptimisticLockingFailureException ex) {
    return problem(
        HttpStatus.CONFLICT, "The resource was changed by another request; reload and retry");
  }

  /** An unknown property in a {@code sort} query parameter. */
  @ExceptionHandler(PropertyReferenceException.class)
  ProblemDetail handleUnknownSortProperty(PropertyReferenceException ex) {
    // The property name is not echoed back, so user input is never reflected into responses.
    return problem(HttpStatus.BAD_REQUEST, "Unknown sort property");
  }

  @ExceptionHandler(Exception.class)
  ProblemDetail handleUnexpected(Exception ex) {
    LOG.error("Unexpected error", ex);
    return problem(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
  }

  /** Adds a field-to-message map so clients can show errors next to form fields. */
  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    Map<String, String> errors = new LinkedHashMap<>();
    for (FieldError error : ex.getBindingResult().getFieldErrors()) {
      errors.putIfAbsent(error.getField(), error.getDefaultMessage());
    }
    ProblemDetail body = problem(HttpStatus.BAD_REQUEST, "Request validation failed");
    body.setProperty("errors", errors);
    return handleExceptionInternal(ex, body, headers, status, request);
  }

  /** RFC 9110 requires a {@code WWW-Authenticate} challenge on every 401. */
  private static ResponseEntity<ProblemDetail> unauthorized(String detail) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        .body(problem(HttpStatus.UNAUTHORIZED, detail));
  }

  private static ProblemDetail problem(HttpStatus status, String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(status.getReasonPhrase());
    return problem;
  }
}
