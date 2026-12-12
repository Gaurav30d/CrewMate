package com.crewmate.social.controller;

import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.repository.SocialAccountRepository;
import com.crewmate.social.service.GoogleTokenClient;
import com.crewmate.social.service.YouTubeChannelClient;
import com.crewmate.social.service.YouTubeOAuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class SocialAccountControllerTest {

    private static final String ACCOUNTS_PATH = "/api/integrations/accounts";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SocialAccountRepository socialAccountRepository;

    @Autowired
    private TokenEncryptionService tokenEncryptionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private GoogleTokenClient googleTokenClient;

    @MockitoBean
    private YouTubeChannelClient youTubeChannelClient;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        socialAccountRepository.deleteAll();
        reset(googleTokenClient, youTubeChannelClient);

        SecretKeySpec secretKey = new SecretKeySpec(
                jwtSecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        );
        testJwtEncoder = NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Test
    void endpointsRequireValidJwt() throws Exception {
        UUID id = UUID.randomUUID();
        mockMvc.perform(get(ACCOUNTS_PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ACCOUNTS_PATH + "/" + id)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(ACCOUNTS_PATH + "/" + id + "/refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    void listsOwnConnectedAccountsOnlyAndNeverExposesCredentialsOrUserId(CapturedOutput logs) throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String rawAccessA = "ya29.userA-secret-access";
        String rawRefreshA = "1//userA-secret-refresh";

        SocialAccount accountA = saveAccount(
                userA, "UC_GAURAV", "Just Being Gaurav", rawAccessA, rawRefreshA, Instant.now().plusSeconds(3600),
                SocialConnectionStatus.ACTIVE
        );
        saveAccount(
                userB, "UC_OTHER", "Other Creator", "ya29.userB-secret", "1//userB-refresh",
                Instant.now().plusSeconds(3600), SocialConnectionStatus.ACTIVE
        );

        MvcResult listResult = mockMvc.perform(get(ACCOUNTS_PATH)
                        .queryParam("platform", "YOUTUBE")
                        .header("Authorization", "Bearer " + createToken(userA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].accountId").value(accountA.getId().toString()))
                .andExpect(jsonPath("$[0].platform").value("YOUTUBE"))
                .andExpect(jsonPath("$[0].externalAccountId").value("UC_GAURAV"))
                .andExpect(jsonPath("$[0].externalAccountName").value("Just Being Gaurav"))
                .andExpect(jsonPath("$[0].externalAccountUrl").value("https://www.youtube.com/channel/UC_GAURAV"))
                .andExpect(jsonPath("$[0].connectionStatus").value("ACTIVE"))
                .andExpect(jsonPath("$[0].grantedScopes.length()").value(2))
                .andExpect(jsonPath("$[0].tokenExpiresAt").isNotEmpty())
                .andExpect(jsonPath("$[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$[0].updatedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].userId").doesNotExist())
                .andExpect(jsonPath("$[0].encryptedAccessToken").doesNotExist())
                .andExpect(jsonPath("$[0].encryptedRefreshToken").doesNotExist())
                .andReturn();

        String body = listResult.getResponse().getContentAsString();
        assertThat(body).doesNotContain(
                rawAccessA,
                rawRefreshA,
                accountA.getEncryptedAccessToken(),
                accountA.getEncryptedRefreshToken(),
                userA.toString(),
                "Other Creator"
        );
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(rawAccessA, rawRefreshA);
    }

    @Test
    void retrievesOwnAccountAndReturnsNotFoundForForeignOrMissingAccount() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        SocialAccount account = saveAccount(
                owner, "UC_OWNER", "Just Being Gaurav", "ya29.owner", "1//owner-refresh",
                Instant.now().plusSeconds(3600), SocialConnectionStatus.ACTIVE
        );

        mockMvc.perform(get(ACCOUNTS_PATH + "/" + account.getId())
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(account.getId().toString()))
                .andExpect(jsonPath("$.externalAccountName").value("Just Being Gaurav"))
                .andExpect(jsonPath("$.userId").doesNotExist())
                .andExpect(jsonPath("$.encryptedAccessToken").doesNotExist());

        mockMvc.perform(get(ACCOUNTS_PATH + "/" + account.getId())
                        .header("Authorization", "Bearer " + createToken(stranger)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get(ACCOUNTS_PATH + "/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + createToken(owner)))
                .andExpect(status().isNotFound());

        mockMvc.perform(post(ACCOUNTS_PATH + "/" + account.getId() + "/refresh")
                        .header("Authorization", "Bearer " + createToken(stranger)))
                .andExpect(status().isNotFound());
    }

    @Test
    void refreshSucceedsWithActiveAccessTokenWithoutCallingTokenEndpoint(CapturedOutput logs) throws Exception {
        UUID userId = UUID.randomUUID();
        String rawAccess = "ya29.active-token-secret";
        SocialAccount account = saveAccount(
                userId, "UC_GAURAV", "Just Being Gaurav", rawAccess, "1//refresh-secret",
                Instant.now().plusSeconds(1800), SocialConnectionStatus.ACTIVE
        );

        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh(rawAccess))
                .thenReturn(new YouTubeChannelInfo(
                        "UC_GAURAV",
                        "Just Being Gaurav Official",
                        "https://www.youtube.com/channel/UC_GAURAV"
                ));

        MvcResult result = mockMvc.perform(post(ACCOUNTS_PATH + "/" + account.getId() + "/refresh")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalAccountName").value("Just Being Gaurav Official"))
                .andExpect(jsonPath("$.connectionStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.encryptedAccessToken").doesNotExist())
                .andReturn();

        verifyNoInteractions(googleTokenClient);
        SocialAccount updated = socialAccountRepository.findById(account.getId()).orElseThrow();
        assertThat(updated.getExternalAccountName()).isEqualTo("Just Being Gaurav Official");
        assertThat(result.getResponse().getContentAsString()).doesNotContain(rawAccess, "1//refresh-secret");
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(rawAccess, "1//refresh-secret");
    }

    @Test
    void refreshRenewsExpiredAccessTokenEncryptsAndPreservesExistingRefreshToken(CapturedOutput logs) throws Exception {
        UUID userId = UUID.randomUUID();
        String oldAccess = "ya29.expired-access-secret";
        String storedRefresh = "1//keep-this-refresh-secret";
        String newAccess = "ya29.brand-new-access-secret";
        Instant newExpiry = Instant.now().plusSeconds(3600);

        SocialAccount account = saveAccount(
                userId, "UC_GAURAV", "Just Being Gaurav", oldAccess, storedRefresh,
                Instant.now().minusSeconds(120), SocialConnectionStatus.ACTIVE
        );
        String originalEncryptedRefresh = account.getEncryptedRefreshToken();

        when(googleTokenClient.refreshAccessToken(storedRefresh))
                .thenReturn(new GoogleTokenResult(
                        newAccess,
                        null,
                        newExpiry,
                        YouTubeOAuthService.YOUTUBE_SCOPES,
                        "Bearer"
                ));
        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh(newAccess))
                .thenReturn(new YouTubeChannelInfo(
                        "UC_GAURAV",
                        "Just Being Gaurav Updated",
                        "https://www.youtube.com/channel/UC_GAURAV"
                ));

        MvcResult result = mockMvc.perform(post(ACCOUNTS_PATH + "/" + account.getId() + "/refresh")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalAccountName").value("Just Being Gaurav Updated"))
                .andExpect(jsonPath("$.connectionStatus").value("ACTIVE"))
                .andReturn();

        SocialAccount refreshed = socialAccountRepository.findById(account.getId()).orElseThrow();
        assertThat(tokenEncryptionService.decrypt(refreshed.getEncryptedAccessToken())).isEqualTo(newAccess);
        assertThat(refreshed.getEncryptedRefreshToken()).isEqualTo(originalEncryptedRefresh);
        assertThat(tokenEncryptionService.decrypt(refreshed.getEncryptedRefreshToken())).isEqualTo(storedRefresh);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(newAccess, storedRefresh, oldAccess);
        assertThat(logs.getOut() + logs.getErr()).doesNotContain(newAccess, storedRefresh, oldAccess);
    }

    @Test
    void revokedOrMissingRefreshTokenTransitionsAccountToNeedsReauthWith409Conflict() throws Exception {
        UUID userId = UUID.randomUUID();

        SocialAccount missingRefreshAccount = saveAccount(
                userId, "UC_NO_REFRESH", "Channel No Refresh", "ya29.expired", null,
                Instant.now().minusSeconds(60), SocialConnectionStatus.ACTIVE
        );

        mockMvc.perform(post(ACCOUNTS_PATH + "/" + missingRefreshAccount.getId() + "/refresh")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message")
                        .value("YouTube authorization has expired or been revoked. Please reconnect your account."));

        assertThat(socialAccountRepository.findById(missingRefreshAccount.getId()).orElseThrow().getStatus())
                .isEqualTo(SocialConnectionStatus.NEEDS_REAUTH);

        SocialAccount revokedRefreshAccount = saveAccount(
                userId, "UC_REVOKED", "Channel Revoked", "ya29.expired", "1//revoked-token",
                Instant.now().minusSeconds(60), SocialConnectionStatus.ACTIVE
        );
        when(googleTokenClient.refreshAccessToken("1//revoked-token"))
                .thenThrow(new GoogleAuthorizationRevokedException());

        mockMvc.perform(post(ACCOUNTS_PATH + "/" + revokedRefreshAccount.getId() + "/refresh")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message")
                        .value("YouTube authorization has expired or been revoked. Please reconnect your account."));

        assertThat(socialAccountRepository.findById(revokedRefreshAccount.getId()).orElseThrow().getStatus())
                .isEqualTo(SocialConnectionStatus.NEEDS_REAUTH);
    }

    @Test
    void temporaryProviderOrNetworkFailureReturns502AndLeavesStatusActive() throws Exception {
        UUID userId = UUID.randomUUID();
        SocialAccount account = saveAccount(
                userId, "UC_GAURAV", "Just Being Gaurav", "ya29.expired", "1//valid-refresh",
                Instant.now().minusSeconds(60), SocialConnectionStatus.ACTIVE
        );

        when(googleTokenClient.refreshAccessToken("1//valid-refresh"))
                .thenThrow(new SocialIntegrationException(
                        HttpStatus.BAD_GATEWAY,
                        "Failed to refresh YouTube account details"
                ));

        mockMvc.perform(post(ACCOUNTS_PATH + "/" + account.getId() + "/refresh")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("Failed to refresh YouTube account details"));

        assertThat(socialAccountRepository.findById(account.getId()).orElseThrow().getStatus())
                .isEqualTo(SocialConnectionStatus.ACTIVE);
    }

    @Test
    void refreshAdvancesUpdatedAtEvenWhenChannelMetadataIsUnchanged() throws Exception {
        UUID userId = UUID.randomUUID();
        SocialAccount account = saveAccount(
                userId, "UC_GAURAV", "Just Being Gaurav", "ya29.active-token", "1//refresh-token",
                Instant.now().plusSeconds(1800), SocialConnectionStatus.ACTIVE
        );
        Instant olderTimestamp = Instant.parse("2026-12-01T00:00:00Z");
        jdbcTemplate.update(
                "UPDATE social_accounts SET updated_at = ? WHERE id = ?",
                java.sql.Timestamp.from(olderTimestamp),
                account.getId()
        );

        when(youTubeChannelClient.fetchAuthenticatedChannelForRefresh("ya29.active-token"))
                .thenReturn(new YouTubeChannelInfo(
                        "UC_GAURAV",
                        "Just Being Gaurav",
                        "https://www.youtube.com/channel/UC_GAURAV"
                ));

        mockMvc.perform(post(ACCOUNTS_PATH + "/" + account.getId() + "/refresh")
                        .header("Authorization", "Bearer " + createToken(userId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalAccountName").value("Just Being Gaurav"));

        Instant refreshedUpdatedAt = socialAccountRepository.findById(account.getId())
                .orElseThrow()
                .getUpdatedAt();
        assertThat(refreshedUpdatedAt).isAfter(olderTimestamp);
    }

    private SocialAccount saveAccount(
            UUID userId,
            String externalId,
            String name,
            String rawAccessToken,
            String rawRefreshToken,
            Instant expiresAt,
            SocialConnectionStatus status
    ) {
        SocialAccount account = new SocialAccount();
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId(externalId);
        account.setExternalAccountName(name);
        account.setExternalAccountUrl("https://www.youtube.com/channel/" + externalId);
        account.setEncryptedAccessToken(tokenEncryptionService.encrypt(rawAccessToken));
        account.setEncryptedRefreshToken(tokenEncryptionService.encryptNullable(rawRefreshToken));
        account.setTokenExpiresAt(expiresAt);
        account.setGrantedScopes(YouTubeOAuthService.YOUTUBE_SCOPES);
        account.setStatus(status);
        return socialAccountRepository.saveAndFlush(account);
    }

    private String createToken(UUID userId) {
        Instant now = Instant.now();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(jwtIssuer)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(900))
                .subject(userId.toString())
                .claim("email", "creator@example.com")
                .build();
        return testJwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
