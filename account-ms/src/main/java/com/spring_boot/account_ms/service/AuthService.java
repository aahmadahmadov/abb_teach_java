package com.spring_boot.account_ms.service;

import com.spring_boot.account_ms.dto.request.LoginRequest;
import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.dto.response.LoginResponse;
import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.exception.ConflictException;
import com.spring_boot.account_ms.exception.UnauthorizedException;
import com.spring_boot.account_ms.mapper.UserMapper;
import com.spring_boot.account_ms.repository.UserRepository;
import com.spring_boot.account_ms.security.jwt.JwtProperties;
import com.spring_boot.account_ms.security.jwt.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final UserMapper userMapper;

    @Transactional
    public UserResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.email())) {
            throw new ConflictException(ErrorCode.USER_EMAIL_EXISTS, request.email());
        }

        User user = userMapper.toEntity(request);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(Role.USER);

        return userMapper.toResponse(userRepository.save(user));
    }

    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.email()).orElse(null);

        if (user == null || !passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new UnauthorizedException(ErrorCode.BAD_CREDENTIALS);
        }

        return new LoginResponse(jwtService.generate(user), JwtService.BEARER,
                jwtProperties.expiration().toSeconds());
    }
}
