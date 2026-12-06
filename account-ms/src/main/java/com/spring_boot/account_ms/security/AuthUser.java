package com.spring_boot.account_ms.security;

import com.spring_boot.account_ms.enums.Role;

public record AuthUser(Long id, String email, Role role) {
}
