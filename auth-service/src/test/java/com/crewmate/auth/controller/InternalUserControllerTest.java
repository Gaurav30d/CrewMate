package com.crewmate.auth.controller;

import com.crewmate.auth.entity.User;
import com.crewmate.auth.repository.UserRepository;
import com.crewmate.auth.security.InternalServiceAuthFilter;
import com.crewmate.auth.service.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InternalUserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Value("${crewmate.internal.secret}")
    private String internalSecret;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
    }

    @Test
    void returnsUserEmailWhenInternalSecretIsValid() throws Exception {
        User user = new User();
        user.setName("Creator Alice");
        user.setEmail("alice@example.com");
        user.setPasswordHash(passwordEncoder.encode("password123"));
        User saved = userRepository.saveAndFlush(user);

        mockMvc.perform(get("/api/internal/users/{userId}/email", saved.getId())
                        .header(InternalServiceAuthFilter.INTERNAL_SECRET_HEADER, internalSecret))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(saved.getId().toString()))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.name").doesNotExist());
    }

    @Test
    void rejectsMissingWrongOrUserJwtAuthOnInternalEndpoint() throws Exception {
        User user = new User();
        user.setName("Creator Bob");
        user.setEmail("bob@example.com");
        user.setPasswordHash(passwordEncoder.encode("password123"));
        User saved = userRepository.saveAndFlush(user);
        String userJwt = jwtService.generateAccessToken(saved.getId(), saved.getEmail());

        mockMvc.perform(get("/api/internal/users/{userId}/email", saved.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/internal/users/{userId}/email", saved.getId())
                        .header(InternalServiceAuthFilter.INTERNAL_SECRET_HEADER, "wrong-secret"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/internal/users/{userId}/email", saved.getId())
                        .header("Authorization", "Bearer " + userJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void internalSecretCannotAccessUserJwtProtectedEndpoints() throws Exception {
        mockMvc.perform(get("/api/auth/me")
                        .header(InternalServiceAuthFilter.INTERNAL_SECRET_HEADER, internalSecret))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void returnsNotFoundForMissingUserAndBadRequestForMalformedUuid() throws Exception {
        mockMvc.perform(get("/api/internal/users/{userId}/email", UUID.randomUUID())
                        .header(InternalServiceAuthFilter.INTERNAL_SECRET_HEADER, internalSecret))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("User not found"));

        mockMvc.perform(get("/api/internal/users/not-a-uuid/email")
                        .header(InternalServiceAuthFilter.INTERNAL_SECRET_HEADER, internalSecret))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }
}
