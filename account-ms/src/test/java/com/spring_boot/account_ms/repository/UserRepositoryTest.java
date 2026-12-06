package com.spring_boot.account_ms.repository;

import com.spring_boot.account_ms.SeedData;
import com.spring_boot.account_ms.TestcontainersConfig;
import com.spring_boot.account_ms.entity.User;
import com.spring_boot.account_ms.enums.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfig.class)
class UserRepositoryTest {

    private static final String UNKNOWN_EMAIL = "nobody@bank.az";

    @Autowired
    private UserRepository userRepository;

    @Test
    void findByEmail_seedAdmin_returnsAdmin() {
        User user = userRepository.findByEmail(SeedData.ADMIN_EMAIL).orElseThrow();

        assertThat(user.getId()).isEqualTo(SeedData.ADMIN_ID);
        assertThat(user.getRole()).isEqualTo(Role.ADMIN);
        assertThat(user.getVersion()).isNotNull();
    }

    @Test
    void findByEmail_unknown_returnsEmpty() {
        assertThat(userRepository.findByEmail(UNKNOWN_EMAIL)).isEmpty();
    }

    @Test
    void existsByEmail_knownAndUnknown_returnsTrueAndFalse() {
        assertThat(userRepository.existsByEmail(SeedData.AYSEL_EMAIL)).isTrue();
        assertThat(userRepository.existsByEmail(UNKNOWN_EMAIL)).isFalse();
    }
}
