package com.crewmate.social.service;

import com.crewmate.social.config.GoogleOAuthConfig;
import com.crewmate.social.config.GoogleOAuthProperties;
import com.crewmate.social.crypto.PkceUtils;
import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.GoogleTokenResult;
import com.crewmate.social.dto.YouTubeChannelInfo;
import com.crewmate.social.dto.YouTubeOAuthConnectionResponse;
import com.crewmate.social.entity.OAuthTransaction;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.OAuthCallbackException;
import com.crewmate.social.exception.SocialIntegrationException;
import com.crewmate.social.repository.OAuthTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class YouTubeOAuthServiceTest {

    private static final String TEST_AES_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));
    private static final Instant FIXED_NOW = Instant.parse("2026-12-12T12:00:00Z");

    @Mock
    private OAuthTransactionRepository oauthTransactionRepository;

    @Mock
    private GoogleTokenClient googleTokenClient;

    @Mock
    private YouTubeChannelClient youTubeChannelClient;

    @Mock
    private SocialAccountService socialAccountService;

    private TokenEncryptionService tokenEncryptionService;
    private GoogleOAuthProperties googleOAuthProperties;
    private YouTubeOAuthService service;

    @BeforeEach
    void setUp() {
        tokenEncryptionService = new TokenEncryptionService(TEST_AES_KEY);
        googleOAuthProperties = new GoogleOAuthProperties(
                "test-google-client-id",
                "super-secret-google-client-secret",
                "http://localhost:8085/api/integrations/youtube/oauth/callback"
        );
        service = new YouTubeOAuthService(
                googleOAuthProperties,
                oauthTransactionRepository,
                tokenEncryptionService,
                googleTokenClient,
                youTubeChannelClient,
                socialAccountService,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void initiatesAuthorizationWithEncodedParametersEncryptedVerifierHashedStateAndTenMinuteExpiry() {
        UUID userId = UUID.randomUUID();
        when(oauthTransactionRepository.saveAndFlush(any(OAuthTransaction.class)))
                .thenAnswer(invocation -> {
                    OAuthTransaction tx = invocation.getArgument(0);
                    tx.setId(UUID.randomUUID());
                    return tx;
                });

        URI uri = service.initiateAuthorization(userId);

        ArgumentCaptor<OAuthTransaction> txCaptor = ArgumentCaptor.forClass(OAuthTransaction.class);
        verify(oauthTransactionRepository).saveAndFlush(txCaptor.capture());
        OAuthTransaction persisted = txCaptor.getValue();

        assertThat(uri.getScheme()).isEqualTo("https");
        assertThat(uri.getHost()).isEqualTo("accounts.google.com");
        assertThat(uri.getPath()).isEqualTo("/o/oauth2/v2/auth");
        assertThat(uri.toString()).doesNotContain("super-secret-google-client-secret");
        assertThat(uri.getRawQuery()).contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fyoutube.readonly%20");

        MultiValueMap<String, String> encodedParams = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
        String rawState = decode(encodedParams.getFirst("state"));
        String codeChallenge = decode(encodedParams.getFirst("code_challenge"));

        assertThat(decode(encodedParams.getFirst("client_id"))).isEqualTo("test-google-client-id");
        assertThat(decode(encodedParams.getFirst("redirect_uri")))
                .isEqualTo("http://localhost:8085/api/integrations/youtube/oauth/callback");
        assertThat(decode(encodedParams.getFirst("response_type"))).isEqualTo("code");
        assertThat(decode(encodedParams.getFirst("scope"))).isEqualTo(YouTubeOAuthService.YOUTUBE_SCOPES);
        assertThat(decode(encodedParams.getFirst("code_challenge_method"))).isEqualTo("S256");
        assertThat(decode(encodedParams.getFirst("access_type"))).isEqualTo("offline");
        assertThat(decode(encodedParams.getFirst("prompt"))).isEqualTo("consent");

        assertThat(persisted.getUserId()).isEqualTo(userId);
        assertThat(persisted.getPlatform()).isEqualTo(SocialPlatform.YOUTUBE);
        assertThat(persisted.getStateHash()).isEqualTo(PkceUtils.hashState(rawState));
        assertThat(persisted.getStateHash()).isNotEqualTo(rawState);
        assertThat(persisted.getCreatedAt()).isEqualTo(FIXED_NOW);
        assertThat(persisted.getExpiresAt()).isEqualTo(FIXED_NOW.plus(Duration.ofMinutes(10)));
        assertThat(persisted.getConsumedAt()).isNull();

        String decryptedVerifier = tokenEncryptionService.decrypt(persisted.getEncryptedCodeVerifier());
        assertThat(persisted.getEncryptedCodeVerifier()).startsWith("v1:");
        assertThat(persisted.getEncryptedCodeVerifier()).doesNotContain(decryptedVerifier);
        assertThat(PkceUtils.deriveCodeChallenge(decryptedVerifier)).isEqualTo(codeChallenge);
    }

    @Test
    void rejectsNullUserId() {
        assertThatThrownBy(() -> service.initiateAuthorization(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("user ID");
    }

    @Test
    void handlesCallbackConsumingTransactionDecryptingVerifierAndConnectingChannel() {
        UUID userId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String rawState = PkceUtils.generateState();
        String stateHash = PkceUtils.hashState(rawState);
        String verifier = PkceUtils.generateCodeVerifier();

        OAuthTransaction tx = new OAuthTransaction();
        tx.setId(txId);
        tx.setUserId(userId);
        tx.setPlatform(SocialPlatform.YOUTUBE);
        tx.setStateHash(stateHash);
        tx.setEncryptedCodeVerifier(tokenEncryptionService.encrypt(verifier));
        tx.setCreatedAt(FIXED_NOW.minusSeconds(60));
        tx.setExpiresAt(FIXED_NOW.plusSeconds(540));

        GoogleTokenResult tokenResult = new GoogleTokenResult(
                "ya29.access",
                "1//refresh",
                FIXED_NOW.plusSeconds(3600),
                YouTubeOAuthService.YOUTUBE_SCOPES,
                "Bearer"
        );
        YouTubeChannelInfo channelInfo = new YouTubeChannelInfo(
                "UC_TEST_1",
                "Test Channel",
                "https://www.youtube.com/channel/UC_TEST_1"
        );
        YouTubeOAuthConnectionResponse expectedResponse = new YouTubeOAuthConnectionResponse(
                true,
                SocialPlatform.YOUTUBE,
                accountId,
                "UC_TEST_1",
                "Test Channel",
                "https://www.youtube.com/channel/UC_TEST_1",
                SocialConnectionStatus.ACTIVE
        );

        when(oauthTransactionRepository.findByStateHashAndPlatform(stateHash, SocialPlatform.YOUTUBE))
                .thenReturn(Optional.of(tx));
        when(oauthTransactionRepository.consumeIfValid(txId, FIXED_NOW, FIXED_NOW)).thenReturn(1);
        when(googleTokenClient.exchangeAuthorizationCode("google-code", verifier)).thenReturn(tokenResult);
        when(youTubeChannelClient.fetchAuthenticatedChannel("ya29.access")).thenReturn(channelInfo);
        when(socialAccountService.connectYouTubeAccount(userId, channelInfo, tokenResult))
                .thenReturn(expectedResponse);

        YouTubeOAuthConnectionResponse actual = service.handleCallback("google-code", rawState, null);

        assertThat(actual).isEqualTo(expectedResponse);
        verify(oauthTransactionRepository).consumeIfValid(txId, FIXED_NOW, FIXED_NOW);
        verify(googleTokenClient).exchangeAuthorizationCode(eq("google-code"), eq(verifier));
    }

    @Test
    void rejectsCallbackWhenAtomicConsumeFailsDueToConcurrentRequestOrTokenExchangeFails() {
        String rawState = PkceUtils.generateState();
        String stateHash = PkceUtils.hashState(rawState);
        String verifier = PkceUtils.generateCodeVerifier();

        OAuthTransaction tx = new OAuthTransaction();
        tx.setId(UUID.randomUUID());
        tx.setUserId(UUID.randomUUID());
        tx.setPlatform(SocialPlatform.YOUTUBE);
        tx.setStateHash(stateHash);
        tx.setEncryptedCodeVerifier(tokenEncryptionService.encrypt(verifier));
        tx.setCreatedAt(FIXED_NOW.minusSeconds(10));
        tx.setExpiresAt(FIXED_NOW.plusSeconds(590));

        when(oauthTransactionRepository.findByStateHashAndPlatform(stateHash, SocialPlatform.YOUTUBE))
                .thenReturn(Optional.of(tx));
        when(oauthTransactionRepository.consumeIfValid(tx.getId(), FIXED_NOW, FIXED_NOW)).thenReturn(0);

        assertThatThrownBy(() -> service.handleCallback("code-1", rawState, null))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> assertThat(((OAuthCallbackException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(googleTokenClient, youTubeChannelClient, socialAccountService);

        when(oauthTransactionRepository.consumeIfValid(tx.getId(), FIXED_NOW, FIXED_NOW)).thenReturn(1);
        when(googleTokenClient.exchangeAuthorizationCode("code-1", verifier))
                .thenThrow(new OAuthCallbackException(HttpStatus.BAD_GATEWAY, "Failed to exchange Google authorization code"));

        assertThatThrownBy(() -> service.handleCallback("code-1", rawState, null))
                .isInstanceOf(OAuthCallbackException.class)
                .satisfies(ex -> assertThat(((OAuthCallbackException) ex).getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
        verifyNoInteractions(youTubeChannelClient, socialAccountService);
    }

    @Test
    void returnsServiceUnavailableWhenGoogleOAuthIsNotConfigured() {
        YouTubeOAuthService unconfiguredService = new YouTubeOAuthService(
                new GoogleOAuthProperties("", "", "http://localhost:8090/api/integrations/youtube/oauth/callback"),
                oauthTransactionRepository,
                tokenEncryptionService,
                googleTokenClient,
                youTubeChannelClient,
                socialAccountService,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );

        assertThatThrownBy(() -> unconfiguredService.initiateAuthorization(UUID.randomUUID()))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                .hasMessage(GoogleOAuthConfig.OAUTH_UNCONFIGURED_MESSAGE);

        assertThatThrownBy(() -> unconfiguredService.handleCallback("code", "state", null))
                .isInstanceOf(SocialIntegrationException.class)
                .satisfies(ex -> assertThat(((SocialIntegrationException) ex).getStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE))
                .hasMessage(GoogleOAuthConfig.OAUTH_UNCONFIGURED_MESSAGE);

        verifyNoInteractions(oauthTransactionRepository, googleTokenClient, youTubeChannelClient, socialAccountService);
    }

    private String decode(String value) {
        return UriUtils.decode(value, StandardCharsets.UTF_8);
    }
}
