package dev.radut.booking.controller;

import dev.radut.booking.dto.AuthResponse;
import dev.radut.booking.dto.LoginRequest;
import dev.radut.booking.dto.RegisterRequest;
import dev.radut.booking.dto.UserResponse;
import dev.radut.booking.service.AuthRateLimiter;
import dev.radut.booking.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication", description = "Customer registration and login")
@SecurityRequirements
public class AuthController {

  private final AuthService authService;
  private final AuthRateLimiter rateLimiter;

  public AuthController(AuthService authService, AuthRateLimiter rateLimiter) {
    this.authService = authService;
    this.rateLimiter = rateLimiter;
  }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Register a customer account")
  @ApiResponse(responseCode = "201", description = "Account created")
  @ApiResponse(responseCode = "400", description = "Invalid input")
  @ApiResponse(responseCode = "409", description = "Email already registered")
  @ApiResponse(responseCode = "429", description = "Too many attempts from this address")
  public UserResponse register(
      @Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
    rateLimiter.acquire(http.getRemoteAddr());
    return authService.register(request);
  }

  @PostMapping("/login")
  @Operation(summary = "Exchange email and password for a JWT access token")
  @ApiResponse(responseCode = "200", description = "Token issued")
  @ApiResponse(responseCode = "401", description = "Invalid email or password")
  @ApiResponse(responseCode = "429", description = "Too many attempts from this address")
  public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
    rateLimiter.acquire(http.getRemoteAddr());
    return authService.login(request);
  }
}
