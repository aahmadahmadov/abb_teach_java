package com.spring_boot.account_ms.service;

import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.exception.NotFoundException;
import com.spring_boot.account_ms.mapper.UserMapper;
import com.spring_boot.account_ms.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    public UserResponse getById(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(ErrorCode.USER_NOT_FOUND, id));

        return userMapper.toResponse(user);
    }

    public Page<UserResponse> getAll(Pageable pageable) {
        return userRepository.findAll(pageable).map(userMapper::toResponse);
    }
}
