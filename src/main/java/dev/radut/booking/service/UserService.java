package dev.radut.booking.service;

import dev.radut.booking.dto.PageResponse;
import dev.radut.booking.dto.UserResponse;
import dev.radut.booking.exception.ResourceNotFoundException;
import dev.radut.booking.mapper.UserMapper;
import dev.radut.booking.repository.UserRepository;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read access to user accounts. */
@Service
@Transactional(readOnly = true)
public class UserService {

  static final Set<String> SORTABLE_FIELDS = Set.of("id", "email", "fullName", "createdAt");

  private final UserRepository userRepository;
  private final UserMapper userMapper;

  public UserService(UserRepository userRepository, UserMapper userMapper) {
    this.userRepository = userRepository;
    this.userMapper = userMapper;
  }

  public UserResponse getById(long id) {
    return userRepository
        .findById(id)
        .map(userMapper::toResponse)
        .orElseThrow(() -> new ResourceNotFoundException("User", id));
  }

  public PageResponse<UserResponse> list(Pageable pageable) {
    SortableFields.require(pageable, SORTABLE_FIELDS);
    return PageResponse.from(userRepository.findAll(pageable).map(userMapper::toResponse));
  }
}
