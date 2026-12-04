package com.pase.auth_service.repository;

import com.pase.auth_service.entity.Role;
import com.pase.auth_service.entity.User;
import com.pase.auth_service.support.PostgresContainerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfig.class)
@ActiveProfiles("test")
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void cleanUp() {
        userRepository.deleteAll();
    }

    @Test
    void savesUserAndGeneratesUuid() {
        User saved = userRepository.saveAndFlush(new User("ana@example.com", "$2a$hash", Role.USER));

        assertThat(saved.getId()).isNotNull();
        assertThat(userRepository.findById(saved.getId()))
                .get()
                .extracting(User::getEmail, User::getRole)
                .containsExactly("ana@example.com", Role.USER);
    }

    @Test
    void findByEmailReturnsUser() {
        userRepository.saveAndFlush(new User("ana@example.com", "$2a$hash", Role.USER));

        assertThat(userRepository.findByEmail("ana@example.com")).isPresent();
        assertThat(userRepository.findByEmail("nobody@example.com")).isEmpty();
    }

    @Test
    void emailMustBeUnique() {
        userRepository.saveAndFlush(new User("ana@example.com", "$2a$hash", Role.USER));

        assertThatThrownBy(() -> userRepository.saveAndFlush(new User("ana@example.com", "$2a$other", Role.USER)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void existsByEmail() {
        userRepository.saveAndFlush(new User("ana@example.com", "$2a$hash", Role.USER));

        assertThat(userRepository.existsByEmail("ana@example.com")).isTrue();
        assertThat(userRepository.existsByEmail("nobody@example.com")).isFalse();
    }
}
