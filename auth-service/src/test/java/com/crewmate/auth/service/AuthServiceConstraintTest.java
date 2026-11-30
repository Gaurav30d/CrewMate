package com.crewmate.auth.service;

import com.crewmate.auth.common.exception.DuplicateEmailException;
import com.crewmate.auth.dto.RegisterRequest;
import com.crewmate.auth.entity.User;
import com.crewmate.auth.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceConstraintTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AuthService authService;

    @Test
    void registerTranslatesEmailUniqueConstraintViolationToDuplicateEmailException() {
        RegisterRequest request = new RegisterRequest("Alice", "alice@example.com", "password123");
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("$2a$10$encoded");

        SQLException sqlException = new SQLException(
                "Duplicate entry 'alice@example.com' for key 'users.uk_users_email'",
                "23000",
                1062
        );
        ConstraintViolationException hibernateException = new ConstraintViolationException(
                "could not execute statement",
                sqlException,
                ConstraintViolationException.ConstraintKind.UNIQUE,
                "users.uk_users_email"
        );
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("constraint violation", hibernateException));

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(DuplicateEmailException.class)
                .hasMessage("Email is already registered");
    }

    @Test
    void registerDoesNotTranslateUnrelatedDataIntegrityViolation() {
        RegisterRequest request = new RegisterRequest("Alice", "alice@example.com", "password123");
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("$2a$10$encoded");

        SQLException sqlException = new SQLException("Column 'name' cannot be null", "23000", 1048);
        ConstraintViolationException notNullViolation = new ConstraintViolationException(
                "could not execute statement",
                sqlException,
                ConstraintViolationException.ConstraintKind.NOT_NULL,
                "name"
        );
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("not null violation", notNullViolation));

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(DuplicateEmailException.class);
    }

    @Test
    void registerDoesNotTranslateDifferentUniqueConstraintViolation() {
        RegisterRequest request = new RegisterRequest("Alice", "alice@example.com", "password123");
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("$2a$10$encoded");

        SQLException sqlException = new SQLException(
                "Duplicate entry 'alice' for key 'users.uk_users_handle'",
                "23000",
                1062
        );
        ConstraintViolationException otherUniqueViolation = new ConstraintViolationException(
                "could not execute statement",
                sqlException,
                ConstraintViolationException.ConstraintKind.UNIQUE,
                "users.uk_users_handle"
        );
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("other unique violation", otherUniqueViolation));

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(DuplicateEmailException.class);
    }
}
