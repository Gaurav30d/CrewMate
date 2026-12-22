package com.crewmate.social.service;

import com.crewmate.social.config.AnalyticsCacheProperties;
import com.crewmate.social.crypto.TokenEncryptionService;
import com.crewmate.social.dto.ChannelAnalyticsResponse;
import com.crewmate.social.dto.ChannelAnalyticsSummary;
import com.crewmate.social.dto.VideoAnalyticsItem;
import com.crewmate.social.dto.VideoAnalyticsMetrics;
import com.crewmate.social.dto.VideoAnalyticsPageResponse;
import com.crewmate.social.entity.SocialAccount;
import com.crewmate.social.entity.SocialConnectionStatus;
import com.crewmate.social.entity.SocialPlatform;
import com.crewmate.social.exception.GoogleAuthorizationRevokedException;
import com.crewmate.social.exception.ResourceNotFoundException;
import com.crewmate.social.repository.SocialAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class YouTubeAnalyticsCacheTest {

    private static final Duration TTL = Duration.ofMinutes(15);
    private static final Instant UPDATED_AT = Instant.parse("2026-12-14T06:00:00Z");
    private static final LocalDate START = LocalDate.parse("2026-11-01");
    private static final LocalDate END = LocalDate.parse("2026-11-28");

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private final Map<String, String> redis = new HashMap<>();
    private final AtomicInteger loads = new AtomicInteger();

    private YouTubeAnalyticsCache cache;

    static YouTubeAnalyticsCache disabledCache() {
        return new YouTubeAnalyticsCache(null, JsonMapper.builder().build(), new AnalyticsCacheProperties(false, null));
    }

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(anyString())).thenAnswer(call -> redis.get(call.<String>getArgument(0)));
        doAnswer(call -> redis.put(call.getArgument(0), call.getArgument(1)))
                .when(valueOperations).set(anyString(), anyString(), any(Duration.class));
        cache = new YouTubeAnalyticsCache(
                redisTemplate, JsonMapper.builder().build(), new AnalyticsCacheProperties(true, TTL)
        );
    }

    @Test
    void missLoadsAndStoresWithTtlThenHitReturnsEqualResponseWithoutLoading() {
        SocialAccount account = account(UUID.randomUUID(), UUID.randomUUID());

        ChannelAnalyticsResponse first = loadChannel(account, END);
        ChannelAnalyticsResponse second = loadChannel(account, END);

        assertThat(second).isEqualTo(first);
        assertThat(loads).hasValue(1);
        verify(valueOperations).set(anyString(), anyString(), eq(TTL));
    }

    @Test
    void videoPageWithNullableFieldsSurvivesRoundTrip() {
        SocialAccount account = account(UUID.randomUUID(), UUID.randomUUID());
        VideoAnalyticsPageResponse page = new VideoAnalyticsPageResponse(
                List.of(
                        new VideoAnalyticsItem("v1", "Title", "Text", "https://img", UPDATED_AT, 61L, "public",
                                VideoAnalyticsMetrics.empty()),
                        new VideoAnalyticsItem("v2", "", "", null, null, null, null, VideoAnalyticsMetrics.empty())
                ),
                "next", null, 2, START, END
        );

        cache.getOrLoad(account, "videos", List.of(START), VideoAnalyticsPageResponse.class, () -> page);
        VideoAnalyticsPageResponse cached = cache.getOrLoad(account, "videos", List.of(START),
                VideoAnalyticsPageResponse.class, () -> {
                    throw new AssertionError("expected a cache hit");
                });

        assertThat(cached).isEqualTo(page);
    }

    @Test
    void keysAreIsolatedByUserAccountAndParameters() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        loadChannel(account(userId, accountId), END);
        loadChannel(account(UUID.randomUUID(), accountId), END);
        loadChannel(account(userId, UUID.randomUUID()), END);
        loadChannel(account(userId, accountId), END.minusDays(1));

        assertThat(loads).hasValue(4);
        assertThat(redis).hasSize(4);
        assertThat(redis.keySet()).filteredOn(key -> key.contains(userId.toString())).hasSize(3);
    }

    @Test
    void accountChangeInvalidatesPreviousEntries() {
        SocialAccount account = account(UUID.randomUUID(), UUID.randomUUID());
        loadChannel(account, END);

        account.setUpdatedAt(UPDATED_AT.plusSeconds(1));
        loadChannel(account, END);

        assertThat(loads).hasValue(2);
    }

    @Test
    void redisOutageFallsBackToLoaderAndSkipsWrite() {
        when(valueOperations.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        assertThat(loadChannel(account(UUID.randomUUID(), UUID.randomUUID()), END)).isNotNull();

        assertThat(loads).hasValue(1);
        verify(valueOperations, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void failedWriteStillReturnsLoadedResponse() {
        doThrow(new RedisConnectionFailureException("down"))
                .when(valueOperations).set(anyString(), anyString(), any(Duration.class));

        assertThat(loadChannel(account(UUID.randomUUID(), UUID.randomUUID()), END)).isNotNull();
    }

    @Test
    void unreadableEntryIsReloaded() {
        SocialAccount account = account(UUID.randomUUID(), UUID.randomUUID());
        loadChannel(account, END);
        redis.replaceAll((key, value) -> "{not json");

        assertThat(loadChannel(account, END)).isNotNull();
        assertThat(loads).hasValue(2);
    }

    @Test
    void loaderFailuresPropagateAndAreNotCached() {
        SocialAccount account = account(UUID.randomUUID(), UUID.randomUUID());

        assertThatThrownBy(() -> cache.getOrLoad(account, "channel", List.of(), ChannelAnalyticsResponse.class, () -> {
            throw new GoogleAuthorizationRevokedException();
        })).isInstanceOf(GoogleAuthorizationRevokedException.class);
        assertThat(redis).isEmpty();
    }

    @Test
    void tokensAreNeverWrittenToRedis() {
        SocialAccount account = account(UUID.randomUUID(), UUID.randomUUID());
        account.setEncryptedAccessToken("ACCESS-CIPHERTEXT");
        account.setEncryptedRefreshToken("REFRESH-CIPHERTEXT");

        loadChannel(account, END);

        assertThat(redis.toString()).doesNotContainIgnoringCase("ciphertext").doesNotContainIgnoringCase("token");
    }

    @Test
    void ownershipAndStatusAreCheckedBeforeTheCacheIsRead() {
        SocialAccountRepository repository = org.mockito.Mockito.mock(SocialAccountRepository.class);
        SocialAccountService accountService = new SocialAccountService(
                repository, org.mockito.Mockito.mock(TokenEncryptionService.class)
        );
        YouTubeAnalyticsService service = new YouTubeAnalyticsService(
                accountService, null, null, cache, Clock.fixed(UPDATED_AT, ZoneOffset.UTC)
        );
        UUID owner = UUID.randomUUID();
        SocialAccount account = account(owner, UUID.randomUUID());
        account.setStatus(SocialConnectionStatus.NEEDS_REAUTH);
        when(repository.findByIdAndUserId(account.getId(), owner)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> service.getChannelAnalytics(UUID.randomUUID(), account.getId(), START, END))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.getChannelAnalytics(owner, account.getId(), START, END))
                .isInstanceOf(GoogleAuthorizationRevokedException.class);
        verifyNoInteractions(redisTemplate);
    }

    private ChannelAnalyticsResponse loadChannel(SocialAccount account, LocalDate endDate) {
        return cache.getOrLoad(account, "channel", List.of(START, endDate), ChannelAnalyticsResponse.class, () -> {
            loads.incrementAndGet();
            return new ChannelAnalyticsResponse(
                    account.getId(), "UC_1", "Channel", START, endDate, ChannelAnalyticsSummary.empty(), List.of()
            );
        });
    }

    private static SocialAccount account(UUID userId, UUID accountId) {
        SocialAccount account = new SocialAccount();
        account.setId(accountId);
        account.setUserId(userId);
        account.setPlatform(SocialPlatform.YOUTUBE);
        account.setExternalAccountId("UC_1");
        account.setStatus(SocialConnectionStatus.ACTIVE);
        account.setGrantedScopes(YouTubeOAuthService.YOUTUBE_SCOPES);
        account.setUpdatedAt(UPDATED_AT);
        return account;
    }
}
