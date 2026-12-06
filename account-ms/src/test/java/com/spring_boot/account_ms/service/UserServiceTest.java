package com.spring_boot.account_ms.service;

import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.exception.BadRequestException;
import com.spring_boot.account_ms.exception.NotFoundException;
import com.spring_boot.account_ms.mapper.UserMapper;
import com.spring_boot.account_ms.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final Long USER_ID = 2L;
    private static final Long UNKNOWN_ID = 99L;
    private static final String EMAIL = "aysel@bank.az";
    private static final String FORBIDDEN_SORT_FIELD = "password";
    private static final int PAGE = 0;
    private static final int PAGE_SIZE = 20;

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private UserService userService;

    @Test
    void getById_found_returnsUser() {
        User user = TestData.user(USER_ID, EMAIL, Role.USER);
        UserResponse response = userResponse();
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(userMapper.toResponse(user)).thenReturn(response);

        UserResponse result = userService.getById(USER_ID);

        assertThat(result).isEqualTo(response);
    }

    @Test
    void getById_notFound_throwsNotFound() {
        when(userRepository.findById(UNKNOWN_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getById(UNKNOWN_ID))
                .isInstanceOf(NotFoundException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
    }

    @Test
    void getAll_sortByAllowedFields_returnsMappedPage() {
        Pageable pageable = PageRequest.of(PAGE, PAGE_SIZE, Sort.by("email").and(Sort.by(UserService.SORT_BY_ID)));
        User user = TestData.user(USER_ID, EMAIL, Role.USER);
        UserResponse response = userResponse();
        when(userRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(user), pageable, 1));
        when(userMapper.toResponse(user)).thenReturn(response);

        Page<UserResponse> result = userService.getAll(pageable);

        assertThat(result.getContent()).containsExactly(response);
        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void getAll_unsorted_returnsEmptyPage() {
        Pageable pageable = PageRequest.of(PAGE, PAGE_SIZE);
        when(userRepository.findAll(pageable)).thenReturn(Page.empty(pageable));

        Page<UserResponse> result = userService.getAll(pageable);

        assertThat(result.getContent()).isEmpty();
    }

    @Test
    void getAll_sortByNotAllowedField_throwsBadRequest() {
        Pageable pageable = PageRequest.of(PAGE, PAGE_SIZE, Sort.by(FORBIDDEN_SORT_FIELD));

        assertThatThrownBy(() -> userService.getAll(pageable))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_SORT_FIELD)
                .extracting("args")
                .isEqualTo(new Object[]{FORBIDDEN_SORT_FIELD, UserService.ALLOWED_SORT_FIELDS});
        verify(userRepository, never()).findAll(any(Pageable.class));
    }

    private UserResponse userResponse() {
        return new UserResponse(USER_ID, TestData.FIRST_NAME, TestData.LAST_NAME, EMAIL, Role.USER, null);
    }
}
