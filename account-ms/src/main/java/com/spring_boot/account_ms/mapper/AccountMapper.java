package com.spring_boot.account_ms.mapper;

import com.spring_boot.account_ms.dto.response.AccountResponse;
import com.spring_boot.account_ms.entity.Account;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring")
public interface AccountMapper {

    @Mapping(target = "userId", source = "user.id")
    AccountResponse toResponse(Account account);

    List<AccountResponse> toResponseList(List<Account> accounts);
}
