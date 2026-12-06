package com.spring_boot.payment_ms.security;

import com.spring_boot.payment_ms.enums.Role;

public record AuthUser(Long id, String email, Role role) {
}
