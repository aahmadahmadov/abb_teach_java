package com.spring_boot.account_ms.mapper;

import com.spring_boot.account_ms.dto.request.RegisterRequest;
import com.spring_boot.account_ms.dto.response.UserResponse;
import com.spring_boot.account_ms.entity.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(target = "password", ignore = true)
    @Mapping(target = "role", ignore = true)
    User toEntity(RegisterRequest request);

    UserResponse toResponse(User user);
}
