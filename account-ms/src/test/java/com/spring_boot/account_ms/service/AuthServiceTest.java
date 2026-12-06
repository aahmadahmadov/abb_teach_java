package com.spring_boot.account_ms.service;

import com.spring_boot.account_ms.TestData;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String EMAIL = "aysel@bank.az";
    private static final String PASSWORD = "Test1234";
    private static final String MIXED_CASE_EMAIL = " Aysel@Bank.az ";
    private static final String WRONG_PASSWORD = "wrong-password";
    private static final String TOKEN = "token";
    private static final Long USER_ID = 2L;
    private static final Duration EXPIRATION = Duration.ofHours(1);

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private JwtProperties jwtProperties;

    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private AuthService authService;

    @Test
    void register_emailExists_throwsConflict() {
        when(userRepository.existsByEmail(EMAIL)).thenReturn(true);

        assertThatThrownBy(() -> authService.register(registerRequest(MIXED_CASE_EMAIL)))
                .isInstanceOf(ConflictException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.USER_EMAIL_EXISTS);
        verify(userRepository, never()).save(any());
    }

    @Test
    void register_newEmail_savesUserWithEncodedPasswordAndUserRole() {
        RegisterRequest request = registerRequest(MIXED_CASE_EMAIL);
        User user = new User();
        UserResponse response = new UserResponse(USER_ID, TestData.FIRST_NAME, TestData.LAST_NAME, EMAIL, Role.USER, null);
        when(userRepository.existsByEmail(EMAIL)).thenReturn(false);
        when(userMapper.toEntity(request)).thenReturn(user);
        when(passwordEncoder.encode(PASSWORD)).thenReturn(TestData.ENCODED_PASSWORD);
        when(userRepository.save(user)).thenReturn(user);
        when(userMapper.toResponse(user)).thenReturn(response);

        UserResponse result = authService.register(request);

        assertThat(result).isEqualTo(response);
        assertThat(user.getPassword()).isEqualTo(TestData.ENCODED_PASSWORD);
        assertThat(user.getRole()).isEqualTo(Role.USER);
    }

    @Test
    void login_unknownEmail_throwsUnauthorized() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, PASSWORD)))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.BAD_CREDENTIALS);
    }

    @Test
    void login_wrongPassword_throwsUnauthorized() {
        User user = TestData.user(USER_ID, EMAIL, Role.USER);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(WRONG_PASSWORD, user.getPassword())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest(EMAIL, WRONG_PASSWORD)))
                .isInstanceOf(UnauthorizedException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.BAD_CREDENTIALS);
        verify(jwtService, never()).generate(any());
    }

    @Test
    void login_validCredentials_returnsBearerToken() {
        User user = TestData.user(USER_ID, EMAIL, Role.USER);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(PASSWORD, user.getPassword())).thenReturn(true);
        when(jwtService.generate(user)).thenReturn(TOKEN);
        when(jwtProperties.expiration()).thenReturn(EXPIRATION);

        LoginResponse result = authService.login(new LoginRequest(MIXED_CASE_EMAIL, PASSWORD));

        assertThat(result.accessToken()).isEqualTo(TOKEN);
        assertThat(result.tokenType()).isEqualTo(JwtService.BEARER);
        assertThat(result.expiresIn()).isEqualTo(EXPIRATION.toSeconds());
    }

    private RegisterRequest registerRequest(String email) {
        return new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, email, PASSWORD);
    }
}
