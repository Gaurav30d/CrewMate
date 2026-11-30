package com.crewmate.auth.controller;

import com.crewmate.auth.entity.User;
import com.crewmate.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthLoginAndJwtTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private User registeredUser;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();

        User user = new User();
        user.setName("Alice Creator");
        user.setEmail("alice@example.com");
        user.setPasswordHash(passwordEncoder.encode("password123"));
        registeredUser = userRepository.saveAndFlush(user);
    }

    @Test
    void loginSuccessReturnsJwtAndSafeUserDetailsAndAccessesMe() throws Exception {
        String loginRequest = """
                {
                  "email": "  ALICE@example.com ",
                  "password": "password123"
                }
                """;

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.id").value(registeredUser.getId().toString()))
                .andExpect(jsonPath("$.user.name").value("Alice Creator"))
                .andExpect(jsonPath("$.user.email").value("alice@example.com"))
                .andExpect(jsonPath("$.user.password").doesNotExist())
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn();

        JsonNode body = objectMapper.readTree(loginResult.getResponse().getContentAsString());
        String token = body.get("accessToken").asString();

        Jwt decodedJwt = jwtDecoder.decode(token);
        assertThat(decodedJwt.getSubject()).isEqualTo(registeredUser.getId().toString());
        assertThat(decodedJwt.getClaimAsString("email")).isEqualTo("alice@example.com");
        assertThat(decodedJwt.getClaimAsString("iss")).isEqualTo("crewmate-auth-service");
        assertThat(decodedJwt.getIssuedAt()).isNotNull();
        assertThat(decodedJwt.getExpiresAt()).isNotNull();
        assertThat(decodedJwt.getClaims()).doesNotContainKeys("password", "passwordHash");

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(registeredUser.getId().toString()))
                .andExpect(jsonPath("$.name").value("Alice Creator"))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void loginFailsWithIncorrectPasswordUsingGenericErrorResponse() throws Exception {
        String loginRequest = """
                {
                  "email": "alice@example.com",
                  "password": "wrong-password"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andExpect(jsonPath("$.path").value("/api/auth/login"));
    }

    @Test
    void loginFailsWithUnknownEmailUsingSameGenericErrorResponse() throws Exception {
        String loginRequest = """
                {
                  "email": "unknown@example.com",
                  "password": "password123"
                }
                """;

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequest))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andExpect(jsonPath("$.path").value("/api/auth/login"));
    }

    @Test
    void meRejectsMissingToken() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/auth/me"));
    }

    @Test
    void meRejectsMalformedTokenWithoutLeakingValidationDetails() throws Exception {
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer not-a-valid-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Authentication is required or the token is invalid"))
                .andExpect(jsonPath("$.message").value(not(containsString("Nimbus"))))
                .andExpect(jsonPath("$.path").value("/api/auth/me"));
    }

    @Test
    void meRejectsExpiredToken() throws Exception {
        Instant issuedAt = Instant.now().minusSeconds(1200);
        Instant expiresAt = Instant.now().minusSeconds(600);

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("crewmate-auth-service")
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(registeredUser.getId().toString())
                .claim("email", registeredUser.getEmail())
                .build();
        String expiredToken = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required or the token is invalid"))
                .andExpect(jsonPath("$.message").value(not(containsString("expired at"))))
                .andExpect(jsonPath("$.path").value("/api/auth/me"));
    }

    @Test
    void meRejectsTokenSignedWithDifferentSecret() throws Exception {
        SecretKeySpec otherKey = new SecretKeySpec(
                "different-secret-key-at-least-32-bytes-long".getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        JwtEncoder otherEncoder = NimbusJwtEncoder.withSecretKey(otherKey)
                .algorithm(MacAlgorithm.HS256)
                .build();

        Instant now = Instant.now();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("crewmate-auth-service")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .subject(registeredUser.getId().toString())
                .claim("email", registeredUser.getEmail())
                .build();
        String wrongSignatureToken = otherEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + wrongSignatureToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required or the token is invalid"));
    }

    @Test
    void meRejectsTokenWithWrongIssuer() throws Exception {
        Instant now = Instant.now();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("wrong-issuer")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .subject(registeredUser.getId().toString())
                .claim("email", registeredUser.getEmail())
                .build();
        String wrongIssuerToken = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + wrongIssuerToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Authentication is required or the token is invalid"));
    }

    @Test
    void meRejectsHttpBasicAuthentication() throws Exception {
        String basicAuth = Base64.getEncoder()
                .encodeToString("alice@example.com:password123".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Basic " + basicAuth))
                .andExpect(status().isUnauthorized());
    }
}
