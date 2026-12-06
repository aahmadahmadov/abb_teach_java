package com.spring_boot.account_ms.mapper;

import com.spring_boot.account_ms.TestData;
import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.Role;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserMapperTest {

    private static final Long USER_ID = 2L;
    private static final String EMAIL = "aysel@bank.az";

    private final UserMapper userMapper = new UserMapperImpl();

    @Test
    void toEntity_request_copiesNamesAndEmailButNotPasswordOrRole() {
        RegisterRequest request = new RegisterRequest(TestData.FIRST_NAME, TestData.LAST_NAME, EMAIL, "Test1234");

        User result = userMapper.toEntity(request);

        assertThat(result.getFirstName()).isEqualTo(TestData.FIRST_NAME);
        assertThat(result.getLastName()).isEqualTo(TestData.LAST_NAME);
        assertThat(result.getEmail()).isEqualTo(EMAIL);
        assertThat(result.getPassword()).isNull();
        assertThat(result.getRole()).isNull();
        assertThat(result.getId()).isNull();
    }

    @Test
    void toEntity_null_returnsNull() {
        assertThat(userMapper.toEntity(null)).isNull();
    }

    @Test
    void toResponse_user_copiesFieldsWithoutPassword() {
        User user = TestData.user(USER_ID, EMAIL, Role.ADMIN);

        UserResponse result = userMapper.toResponse(user);

        assertThat(result.id()).isEqualTo(USER_ID);
        assertThat(result.email()).isEqualTo(EMAIL);
        assertThat(result.role()).isEqualTo(Role.ADMIN);
        assertThat(result.firstName()).isEqualTo(TestData.FIRST_NAME);
    }

    @Test
    void toResponse_null_returnsNull() {
        assertThat(userMapper.toResponse(null)).isNull();
    }
}
