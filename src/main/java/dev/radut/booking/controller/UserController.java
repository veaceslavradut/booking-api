package dev.radut.booking.controller;

import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.dto.UserResponse;
import dev.radut.booking.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@Tag(name = "Users", description = "User accounts")
public class UserController {

  private final UserService userService;

  public UserController(UserService userService) {
    this.userService = userService;
  }

  @GetMapping("/me")
  @Operation(summary = "Get the account of the current user")
  public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
    return userService.getById(Long.parseLong(jwt.getSubject()));
  }

  @GetMapping
  @PreAuthorize("hasRole('ADMIN')")
  @Operation(summary = "List all accounts (admin only)")
  public PageResponse<UserResponse> list(
      @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pageable) {
    return userService.list(pageable);
  }
}
