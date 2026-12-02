package dev.radut.booking.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A signed JWT to send as {@code Authorization: Bearer <accessToken>}. */
public record AuthResponse(
    String accessToken,
    @Schema(example = "Bearer") String tokenType,
    @Schema(description = "Token lifetime in seconds", example = "3600") long expiresIn) {

  public static AuthResponse bearer(String accessToken, long expiresIn) {
    return new AuthResponse(accessToken, "Bearer", expiresIn);
  }
}
