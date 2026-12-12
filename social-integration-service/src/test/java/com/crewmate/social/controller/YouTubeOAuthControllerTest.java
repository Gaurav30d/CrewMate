package com.crewmate.social.controller;

import com.crewmate.social.crypto.PkceUtils;
import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.entity.OAuthTransaction;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.repository.OAuthTransactionRepository;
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
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class YouTubeOAuthControllerTest {

    private static final String AUTHORIZE_PATH = "/api/integrations/youtube/oauth/authorize";
    private static final String CALLBACK_PATH = "/api/integrations/youtube/oauth/callback";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private OAuthTransactionRepository oauthTransactionRepository;

    @Autowired
    private SocialAccountRepository socialAccountRepository;

    @Autowired
    private TokenEncryptionService tokenEncryptionService;

    @MockitoBean
    private GoogleTokenClient googleTokenClient;

    @MockitoBean
    private YouTubeChannelClient youTubeChannelClient;

    @Value("${crewmate.jwt.secret}")
    private String jwtSecret;

    @Value("${crewmate.jwt.issuer}")
    private String jwtIssuer;

    @Value("${crewmate.oauth.google.client-id}")
    private String googleClientId;

    @Value("${crewmate.oauth.google.client-secret}")
    private String googleClientSecret;

    @Value("${crewmate.oauth.google.redirect-uri}")
    private String googleRedirectUri;

    private JwtEncoder testJwtEncoder;

    @BeforeEach
    void setUp() {
        oauthTransactionRepository.deleteAll();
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
    void authenticatedUserInitiatesYouTubeOAuthRedirectWithSecureTransaction() throws Exception {
        UUID userId = UUID.randomUUID();
        String jwt = createToken(userId, jwtIssuer, Instant.now().plusSeconds(900));

        MvcResult result = mockMvc.perform(get(AUTHORIZE_PATH)
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isFound())
                .andReturn();

        String locationHeader = result.getResponse().getHeader("Location");
        String responseBody = result.getResponse().getContentAsString();
        assertThat(locationHeader).isNotNull().startsWith("https://accounts.google.com/o/oauth2/v2/auth?");
        assertThat(locationHeader).doesNotContain(googleClientSecret);
        assertThat(responseBody).isEmpty();

        MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(URI.create(locationHeader))
                .build()
                .getQueryParams();

        String rawState = decode(params.getFirst("state"));
        String codeChallenge = decode(params.getFirst("code_challenge"));

        assertThat(decode(params.getFirst("client_id"))).isEqualTo(googleClientId);
        assertThat(decode(params.getFirst("redirect_uri"))).isEqualTo(googleRedirectUri);
        assertThat(decode(params.getFirst("response_type"))).isEqualTo("code");
        assertThat(decode(params.getFirst("scope"))).isEqualTo(YouTubeOAuthService.YOUTUBE_SCOPES);
        assertThat(decode(params.getFirst("code_challenge_method"))).isEqualTo("S256");
        assertThat(decode(params.getFirst("access_type"))).isEqualTo("offline");
        assertThat(decode(params.getFirst("prompt"))).isEqualTo("consent");

        List<OAuthTransaction> transactions = oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
        assertThat(transactions).hasSize(1);
        OAuthTransaction transaction = transactions.get(0);

        assertThat(transaction.getPlatform()).isEqualTo(SocialPlatform.YOUTUBE);
        assertThat(transaction.getStateHash()).isEqualTo(PkceUtils.hashState(rawState));
        assertThat(transaction.getStateHash()).isNotEqualTo(rawState);
        assertThat(transaction.isConsumed()).isFalse();
        assertThat(Duration.between(transaction.getCreatedAt(), transaction.getExpiresAt()))
                .isEqualTo(Duration.ofMinutes(10));

        String decryptedVerifier = tokenEncryptionService.decrypt(transaction.getEncryptedCodeVerifier());
        assertThat(transaction.getEncryptedCodeVerifier()).doesNotContain(decryptedVerifier);
        assertThat(locationHeader).doesNotContain(decryptedVerifier);
        assertThat(PkceUtils.deriveCodeChallenge(decryptedVerifier)).isEqualTo(codeChallenge);
        assertThat(socialAccountRepository.count()).isZero();
    }

    @Test
    void differentUsersReceiveIndependentOAuthTransactions() throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();

        MvcResult resultA = mockMvc.perform(get(AUTHORIZE_PATH)
                        .header("Authorization", "Bearer " + createToken(userA, jwtIssuer, Instant.now().plusSeconds(900))))
                .andExpect(status().isFound())
                .andReturn();

        MvcResult resultB = mockMvc.perform(get(AUTHORIZE_PATH)
                        .header("Authorization", "Bearer " + createToken(userB, jwtIssuer, Instant.now().plusSeconds(900))))
                .andExpect(status().isFound())
                .andReturn();

        String stateA = decode(UriComponentsBuilder.fromUriString(resultA.getResponse().getHeader("Location"))
                .build().getQueryParams().getFirst("state"));
        String stateB = decode(UriComponentsBuilder.fromUriString(resultB.getResponse().getHeader("Location"))
                .build().getQueryParams().getFirst("state"));

        assertThat(stateA).isNotEqualTo(stateB);

        List<OAuthTransaction> txA = oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userA);
        List<OAuthTransaction> txB = oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userB);
        assertThat(txA).hasSize(1);
        assertThat(txB).hasSize(1);
        assertThat(txA.get(0).getId()).isNotEqualTo(txB.get(0).getId());
        assertThat(txA.get(0).getStateHash()).isEqualTo(PkceUtils.hashState(stateA));
        assertThat(txB.get(0).getStateHash()).isEqualTo(PkceUtils.hashState(stateB));
    }

    @Test
    void unauthenticatedAndInvalidJwtRequestsAreRejected() throws Exception {
        mockMvc.perform(get(AUTHORIZE_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get(AUTHORIZE_PATH)
                        .header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());

        String expiredToken = createToken(UUID.randomUUID(), jwtIssuer, Instant.now().minusSeconds(60));
        mockMvc.perform(get(AUTHORIZE_PATH)
                        .header("Authorization", "Bearer " + expiredToken))
                .andExpect(status().isUnauthorized());

        String wrongIssuerToken = createToken(UUID.randomUUID(), "wrong-issuer", Instant.now().plusSeconds(900));
        mockMvc.perform(get(AUTHORIZE_PATH)
                        .header("Authorization", "Bearer " + wrongIssuerToken))
                .andExpect(status().isUnauthorized());

        assertThat(oauthTransactionRepository.count()).isZero();
    }

    @Test
    void callbackConnectsYouTubeAccountWithoutJwtEncryptsTokensAndDoesNotExposeSecrets(CapturedOutput logs)
            throws Exception {
        UUID userId = UUID.randomUUID();
        String rawState = initiateForUser(userId);
        OAuthTransaction tx = oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userId).get(0);
        String expectedVerifier = tokenEncryptionService.decrypt(tx.getEncryptedCodeVerifier());

        String rawAuthCode = "4/0A-google-auth-code-secret";
        String rawAccessToken = "ya29.a0-access-secret-value";
        String rawRefreshToken = "1//0g-refresh-secret-value";
        Instant tokenExpiresAt = Instant.now().plusSeconds(3600);

        when(googleTokenClient.exchangeAuthorizationCode(rawAuthCode, expectedVerifier))
                .thenReturn(new GoogleTokenResult(
                        rawAccessToken,
                        rawRefreshToken,
                        tokenExpiresAt,
                        YouTubeOAuthService.YOUTUBE_SCOPES,
                        "Bearer"
                ));
        when(youTubeChannelClient.fetchAuthenticatedChannel(rawAccessToken))
                .thenReturn(new YouTubeChannelInfo(
                        "UC_CREATOR_01",
                        "CrewMate Studio",
                        "https://www.youtube.com/channel/UC_CREATOR_01"
                ));

        MvcResult callbackResult = mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", rawAuthCode)
                        .queryParam("state", rawState))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.platform").value("YOUTUBE"))
                .andExpect(jsonPath("$.accountId").isNotEmpty())
                .andExpect(jsonPath("$.channelId").value("UC_CREATOR_01"))
                .andExpect(jsonPath("$.channelName").value("CrewMate Studio"))
                .andExpect(jsonPath("$.channelUrl").value("https://www.youtube.com/channel/UC_CREATOR_01"))
                .andExpect(jsonPath("$.connectionStatus").value("ACTIVE"))
                .andReturn();

        String responseBody = callbackResult.getResponse().getContentAsString();
        assertThat(responseBody).doesNotContain(
                rawAccessToken,
                rawRefreshToken,
                rawAuthCode,
                rawState,
                expectedVerifier,
                googleClientSecret,
                "encryptedAccessToken",
                "encryptedRefreshToken"
        );

        OAuthTransaction updatedTx = oauthTransactionRepository.findById(tx.getId()).orElseThrow();
        assertThat(updatedTx.isConsumed()).isTrue();

        List<SocialAccount> accounts = socialAccountRepository.findAllByUserIdOrderByCreatedAtDesc(userId);
        assertThat(accounts).hasSize(1);
        SocialAccount saved = accounts.get(0);
        assertThat(saved.getExternalAccountId()).isEqualTo("UC_CREATOR_01");
        assertThat(saved.getExternalAccountName()).isEqualTo("CrewMate Studio");
        assertThat(saved.getStatus()).isEqualTo(SocialConnectionStatus.ACTIVE);
        assertThat(saved.getEncryptedAccessToken()).isNotEqualTo(rawAccessToken);
        assertThat(saved.getEncryptedRefreshToken()).isNotEqualTo(rawRefreshToken);
        assertThat(tokenEncryptionService.decrypt(saved.getEncryptedAccessToken())).isEqualTo(rawAccessToken);
        assertThat(tokenEncryptionService.decrypt(saved.getEncryptedRefreshToken())).isEqualTo(rawRefreshToken);

        String capturedLogs = logs.getOut() + logs.getErr();
        assertThat(capturedLogs).doesNotContain(
                rawAccessToken,
                rawRefreshToken,
                rawAuthCode,
                rawState,
                expectedVerifier,
                googleClientSecret
        );
    }

    @Test
    void callbackValidatesMissingParamsAccessDeniedUnknownExpiredAndReplayedState() throws Exception {
        mockMvc.perform(get(CALLBACK_PATH).queryParam("code", "auth-code"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("OAuth state parameter is required"));

        mockMvc.perform(get(CALLBACK_PATH).queryParam("state", "some-state"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Authorization code is required"));

        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "auth-code")
                        .queryParam("state", "unknown-nonexistent-state"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid or expired OAuth authorization state"));

        // Access denied consumes valid matching state so it cannot be reused
        UUID deniedUser = UUID.randomUUID();
        String deniedState = initiateForUser(deniedUser);
        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("error", "access_denied")
                        .queryParam("state", deniedState))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("YouTube authorization was denied or cancelled"));

        OAuthTransaction deniedTx = oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(deniedUser).get(0);
        assertThat(deniedTx.isConsumed()).isTrue();
        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "auth-code")
                        .queryParam("state", deniedState))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid or expired OAuth authorization state"));

        // Expired transaction fails without revealing user/transaction existence
        String expiredRawState = PkceUtils.generateState();
        OAuthTransaction expiredTx = new OAuthTransaction();
        expiredTx.setUserId(UUID.randomUUID());
        expiredTx.setPlatform(SocialPlatform.YOUTUBE);
        expiredTx.setStateHash(PkceUtils.hashState(expiredRawState));
        expiredTx.setEncryptedCodeVerifier(tokenEncryptionService.encrypt(PkceUtils.generateCodeVerifier()));
        expiredTx.setCreatedAt(Instant.now().minus(Duration.ofMinutes(20)));
        expiredTx.setExpiresAt(Instant.now().minus(Duration.ofMinutes(10)));
        oauthTransactionRepository.saveAndFlush(expiredTx);

        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "auth-code")
                        .queryParam("state", expiredRawState))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid or expired OAuth authorization state"));

        verifyNoInteractions(googleTokenClient, youTubeChannelClient);
    }

    @Test
    void concurrentCallbacksAllowOnlyOneSuccessAndPreventDoubleConsumption() throws Exception {
        UUID userId = UUID.randomUUID();
        String rawState = initiateForUser(userId);
        OAuthTransaction tx = oauthTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userId).get(0);
        String verifier = tokenEncryptionService.decrypt(tx.getEncryptedCodeVerifier());

        when(googleTokenClient.exchangeAuthorizationCode("concurrent-code", verifier))
                .thenReturn(new GoogleTokenResult(
                        "ya29.concurrent-access",
                        "1//concurrent-refresh",
                        Instant.now().plusSeconds(3600),
                        YouTubeOAuthService.YOUTUBE_SCOPES,
                        "Bearer"
                ));
        when(youTubeChannelClient.fetchAuthenticatedChannel("ya29.concurrent-access"))
                .thenReturn(new YouTubeChannelInfo(
                        "UC_CONCURRENT",
                        "Concurrent Channel",
                        "https://www.youtube.com/channel/UC_CONCURRENT"
                ));

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);

        try {
            Callable<Integer> call = () -> {
                ready.countDown();
                assertThat(go.await(5, TimeUnit.SECONDS)).isTrue();
                return mockMvc.perform(get(CALLBACK_PATH)
                                .queryParam("code", "concurrent-code")
                                .queryParam("state", rawState))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            };

            Future<Integer> f1 = pool.submit(call);
            Future<Integer> f2 = pool.submit(call);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();

            List<Integer> statuses = List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(200, 400);
            assertThat(socialAccountRepository.findAllByUserIdOrderByCreatedAtDesc(userId)).hasSize(1);
            verify(googleTokenClient).exchangeAuthorizationCode("concurrent-code", verifier);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void reconnectPreservesRefreshTokenUpdatesAccountWithoutDuplicatesAndAllowsSharedChannelAcrossUsers()
            throws Exception {
        UUID userA = UUID.randomUUID();
        UUID userB = UUID.randomUUID();
        String sharedChannelId = "UC_SHARED_CHANNEL";

        // 1. First connection by User A with refresh token
        String stateA1 = initiateForUser(userA);
        when(googleTokenClient.exchangeAuthorizationCode(eq("code-a1"), anyString()))
                .thenReturn(new GoogleTokenResult(
                        "ya29.access-a1",
                        "1//refresh-a1",
                        Instant.now().plusSeconds(3600),
                        YouTubeOAuthService.YOUTUBE_SCOPES,
                        "Bearer"
                ));
        when(youTubeChannelClient.fetchAuthenticatedChannel("ya29.access-a1"))
                .thenReturn(new YouTubeChannelInfo(
                        sharedChannelId,
                        "Shared Channel v1",
                        "https://www.youtube.com/channel/" + sharedChannelId
                ));

        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "code-a1")
                        .queryParam("state", stateA1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channelName").value("Shared Channel v1"));

        // 2. User A reconnects same channel, Google omits refresh token -> must update existing row & preserve refresh-a1
        String stateA2 = initiateForUser(userA);
        when(googleTokenClient.exchangeAuthorizationCode(eq("code-a2"), anyString()))
                .thenReturn(new GoogleTokenResult(
                        "ya29.access-a2",
                        null,
                        Instant.now().plusSeconds(3600),
                        YouTubeOAuthService.YOUTUBE_SCOPES,
                        "Bearer"
                ));
        when(youTubeChannelClient.fetchAuthenticatedChannel("ya29.access-a2"))
                .thenReturn(new YouTubeChannelInfo(
                        sharedChannelId,
                        "Shared Channel Renamed",
                        "https://www.youtube.com/channel/" + sharedChannelId
                ));

        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "code-a2")
                        .queryParam("state", stateA2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channelName").value("Shared Channel Renamed"));

        List<SocialAccount> userAAccounts = socialAccountRepository.findAllByUserIdOrderByCreatedAtDesc(userA);
        assertThat(userAAccounts).hasSize(1);
        assertThat(userAAccounts.get(0).getExternalAccountName()).isEqualTo("Shared Channel Renamed");
        assertThat(tokenEncryptionService.decrypt(userAAccounts.get(0).getEncryptedAccessToken()))
                .isEqualTo("ya29.access-a2");
        assertThat(tokenEncryptionService.decrypt(userAAccounts.get(0).getEncryptedRefreshToken()))
                .isEqualTo("1//refresh-a1");

        // 3. User B connects the exact same external channel independently
        String stateB = initiateForUser(userB);
        when(googleTokenClient.exchangeAuthorizationCode(eq("code-b1"), anyString()))
                .thenReturn(new GoogleTokenResult(
                        "ya29.access-b1",
                        "1//refresh-b1",
                        Instant.now().plusSeconds(3600),
                        YouTubeOAuthService.YOUTUBE_SCOPES,
                        "Bearer"
                ));
        when(youTubeChannelClient.fetchAuthenticatedChannel("ya29.access-b1"))
                .thenReturn(new YouTubeChannelInfo(
                        sharedChannelId,
                        "Shared Channel Renamed",
                        "https://www.youtube.com/channel/" + sharedChannelId
                ));

        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "code-b1")
                        .queryParam("state", stateB))
                .andExpect(status().isOk());

        assertThat(socialAccountRepository.findAllByUserIdOrderByCreatedAtDesc(userB)).hasSize(1);
        assertThat(socialAccountRepository.count()).isEqualTo(2);
    }

    @Test
    void callbackReturnsSafeErrorsWhenTokenExchangeOrChannelLookupFails() throws Exception {
        UUID user1 = UUID.randomUUID();
        String state1 = initiateForUser(user1);
        when(googleTokenClient.exchangeAuthorizationCode(eq("bad-code"), anyString()))
                .thenThrow(new OAuthCallbackException(HttpStatus.BAD_GATEWAY, "Failed to exchange Google authorization code"));

        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "bad-code")
                        .queryParam("state", state1))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Failed to exchange Google authorization code"));

        UUID user2 = UUID.randomUUID();
        String state2 = initiateForUser(user2);
        when(googleTokenClient.exchangeAuthorizationCode(eq("no-channel-code"), anyString()))
                .thenReturn(new GoogleTokenResult(
                        "ya29.no-channel",
                        null,
                        Instant.now().plusSeconds(3600),
                        YouTubeOAuthService.YOUTUBE_SCOPES,
                        "Bearer"
                ));
        when(youTubeChannelClient.fetchAuthenticatedChannel("ya29.no-channel"))
                .thenThrow(new OAuthCallbackException(
                        HttpStatus.BAD_REQUEST,
                        "No YouTube channel found for the authorized Google account"
                ));

        mockMvc.perform(get(CALLBACK_PATH)
                        .queryParam("code", "no-channel-code")
                        .queryParam("state", state2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("No YouTube channel found for the authorized Google account"));

        assertThat(socialAccountRepository.count()).isZero();
    }

    private String initiateForUser(UUID userId) throws Exception {
        MvcResult result = mockMvc.perform(get(AUTHORIZE_PATH)
                        .header("Authorization", "Bearer " + createToken(userId, jwtIssuer, Instant.now().plusSeconds(900))))
                .andExpect(status().isFound())
                .andReturn();
        return decode(UriComponentsBuilder.fromUriString(result.getResponse().getHeader("Location"))
                .build()
                .getQueryParams()
                .getFirst("state"));
    }

    private String createToken(UUID userId, String issuer, Instant expiresAt) {
        Instant issuedAt = expiresAt.minusSeconds(900);
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject(userId.toString())
                .claim("email", "creator@example.com")
                .build();
        return testJwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private String decode(String value) {
        return UriUtils.decode(value, StandardCharsets.UTF_8);
    }
}
