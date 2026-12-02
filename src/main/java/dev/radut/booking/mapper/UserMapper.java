package dev.radut.booking.mapper;

import dev.radut.booking.domain.User;
import dev.radut.booking.dto.UserResponse;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

  public UserResponse toResponse(User user) {
    return new UserResponse(
        user.getId(), user.getEmail(), user.getFullName(), user.getRole(), user.getCreatedAt());
  }
}
