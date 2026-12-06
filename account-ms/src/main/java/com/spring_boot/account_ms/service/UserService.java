package com.spring_boot.account_ms.service;

import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.exception.BadRequestException;
import com.spring_boot.account_ms.exception.NotFoundException;
import com.spring_boot.account_ms.mapper.UserMapper;
import com.spring_boot.account_ms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    public static final String SORT_BY_ID = "id";

    private static final List<String> SORT_FIELDS = List.of(SORT_BY_ID, "email");

    public static final String ALLOWED_SORT_FIELDS = String.join(", ", SORT_FIELDS);

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    public UserResponse getById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(ErrorCode.USER_NOT_FOUND, id));

        return userMapper.toResponse(user);
    }

    public Page<UserResponse> getAll(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!SORT_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException(ErrorCode.INVALID_SORT_FIELD, order.getProperty(), ALLOWED_SORT_FIELDS);
            }
        }

        return userRepository.findAll(pageable).map(userMapper::toResponse);
    }
}
