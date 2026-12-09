package com.crewmate.auth.service;

import com.crewmate.auth.common.exception.DuplicateEmailException;
import com.crewmate.auth.common.exception.ResourceNotFoundException;
import com.crewmate.auth.config.JwtProperties;
import com.crewmate.auth.dto.InternalUserEmailResponse;
import com.crewmate.auth.dto.LoginRequest;
import com.crewmate.auth.dto.LoginResponse;
import com.crewmate.auth.dto.RegisterRequest;
import com.crewmate.auth.dto.RegisterResponse;
import com.crewmate.auth.dto.UserResponse;
import com.crewmate.auth.entity.User;
import com.crewmate.auth.repository.UserRepository;
import com.crewmate.auth.security.AuthUserDetails;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;

/**
 * Handles user registration, authentication, and current-user lookup.
 */
@Service
public class AuthService {

    private static final String EMAIL_UNIQUE_CONSTRAINT = "uk_users_email";
    private static final String DUPLICATE_EMAIL_MESSAGE = "Email is already registered";
    private static final String TOKEN_TYPE_BEARER = "Bearer";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            JwtProperties jwtProperties
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
    }

    /**
     * Registers a new user after normalizing the email, checking uniqueness, and hashing the password.
     */
    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new DuplicateEmailException(DUPLICATE_EMAIL_MESSAGE);
        }

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));

        try {
            User savedUser = userRepository.saveAndFlush(user);
            return new RegisterResponse(savedUser.getId(), savedUser.getName(), savedUser.getEmail());
        } catch (DataIntegrityViolationException ex) {
            if (isEmailUniqueConstraintViolation(ex)) {
                throw new DuplicateEmailException(DUPLICATE_EMAIL_MESSAGE, ex);
            }
            throw ex;
        }
    }

    /**
     * Authenticates a user by normalized email and password and issues a JWT access token.
     */
    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
        );

        AuthUserDetails userDetails = (AuthUserDetails) authentication.getPrincipal();
        String accessToken = jwtService.generateAccessToken(userDetails.getId(), userDetails.getEmail());

        return new LoginResponse(
                accessToken,
                TOKEN_TYPE_BEARER,
                jwtProperties.accessTokenExpirationSeconds(),
                new UserResponse(userDetails.getId(), userDetails.getName(), userDetails.getEmail())
        );
    }

    /**
     * Retrieves safe profile details for the authenticated user.
     */
    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new InsufficientAuthenticationException("Authenticated user not found"));
        return new UserResponse(user.getId(), user.getName(), user.getEmail());
    }

    /**
     * Looks up a user's email address by ID for trusted internal service-to-service callers.
     */
    @Transactional(readOnly = true)
    public InternalUserEmailResponse getUserEmailById(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return new InternalUserEmailResponse(user.getId(), user.getEmail());
    }

    private boolean isEmailUniqueConstraintViolation(DataIntegrityViolationException ex) {
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException constraintViolation) {
                ConstraintViolationException.ConstraintKind kind = constraintViolation.getKind();
                if (kind != null
                        && kind != ConstraintViolationException.ConstraintKind.UNIQUE
                        && kind != ConstraintViolationException.ConstraintKind.OTHER) {
                    return false;
                }

                String constraintName = constraintViolation.getConstraintName();
                if (constraintName != null
                        && constraintName.toLowerCase(Locale.ROOT).contains(EMAIL_UNIQUE_CONSTRAINT)) {
                    return true;
                }

                SQLException sqlException = constraintViolation.getSQLException();
                return sqlException != null && isUniqueEmailSqlError(sqlException);
            }
            cause = cause.getCause();
        }
        return false;
    }

    private boolean isUniqueEmailSqlError(SQLException sqlException) {
        String sqlState = sqlException.getSQLState();
        boolean isUniqueSqlState = "23505".equals(sqlState)
                || ("23000".equals(sqlState) && sqlException.getErrorCode() == 1062);
        if (!isUniqueSqlState) {
            return false;
        }

        String message = sqlException.getMessage();
        if (message == null) {
            return false;
        }
        String normalizedMessage = message.toLowerCase(Locale.ROOT);
        return normalizedMessage.contains(EMAIL_UNIQUE_CONSTRAINT)
                || normalizedMessage.contains("users(email)")
                || normalizedMessage.contains("for key 'users.email'")
                || normalizedMessage.contains("for key 'email'");
    }
}
