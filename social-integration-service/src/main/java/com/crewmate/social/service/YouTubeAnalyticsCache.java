package com.crewmate.social.service;

import com.crewmate.social.config.AnalyticsCacheProperties;
import com.crewmate.social.entity.SocialAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Read-through Redis cache for YouTube analytics responses.
 * <p>
 * Callers must load the account from the database and verify ownership, status and scopes first; the
 * cache only replaces the Google API calls that follow. Only analytics DTOs are stored, never tokens.
 * <p>
 * The key contains the account's {@code updatedAt}, so reconnecting, refreshing or re-authorizing an
 * account immediately stops old entries from being read, and they then expire by TTL. This needs no
 * key scan and still holds if Redis was unreachable when the account changed.
 * <p>
 * Redis is optional at runtime: any failure falls back to loading from Google.
 */
@Component
@EnableConfigurationProperties(AnalyticsCacheProperties.class)
public class YouTubeAnalyticsCache {

    private static final String KEY_PREFIX = "crewmate:social:youtube-analytics:v1";
    private static final Logger log = LoggerFactory.getLogger(YouTubeAnalyticsCache.class);

    private final StringRedisTemplate redisTemplate;
    private final JsonMapper jsonMapper;
    private final AnalyticsCacheProperties properties;

    public YouTubeAnalyticsCache(
            StringRedisTemplate redisTemplate,
            JsonMapper jsonMapper,
            AnalyticsCacheProperties properties
    ) {
        this.redisTemplate = redisTemplate;
        this.jsonMapper = jsonMapper;
        this.properties = properties;
    }

    /**
     * Returns the cached response or loads and stores it. Loader exceptions propagate and are never cached.
     *
     * @param parameters every request value that changes the response; entries may be {@code null}
     */
    public <T> T getOrLoad(
            SocialAccount account,
            String operation,
            List<?> parameters,
            Class<T> responseType,
            Supplier<T> loader
    ) {
        if (!properties.enabled()) {
            return loader.get();
        }

        String key = buildKey(account, operation, parameters);
        String cachedJson;
        try {
            cachedJson = redisTemplate.opsForValue().get(key);
        } catch (DataAccessException ex) {
            logUnavailable("read", operation, account, ex);
            // Skip the write as well, so an outage costs at most one Redis timeout per request.
            return loader.get();
        }

        T cached = deserialize(cachedJson, responseType, operation, account);
        if (cached != null) {
            log.debug("YouTube analytics cache hit operation={} accountId={}", operation, account.getId());
            return cached;
        }

        T loaded = loader.get();
        store(key, loaded, operation, account);
        return loaded;
    }

    private <T> T deserialize(String json, Class<T> responseType, String operation, SocialAccount account) {
        if (json == null) {
            return null;
        }
        try {
            return jsonMapper.readValue(json, responseType);
        } catch (JacksonException ex) {
            log.warn("Ignoring unreadable YouTube analytics cache entry operation={} accountId={}",
                    operation, account.getId());
            return null;
        }
    }

    private void store(String key, Object response, String operation, SocialAccount account) {
        try {
            redisTemplate.opsForValue().set(key, jsonMapper.writeValueAsString(response), properties.ttl());
        } catch (DataAccessException | JacksonException ex) {
            logUnavailable("write", operation, account, ex);
        }
    }

    private static void logUnavailable(String action, String operation, SocialAccount account, RuntimeException ex) {
        log.warn("YouTube analytics cache {} failed operation={} accountId={} exceptionType={}",
                action, operation, account.getId(), ex.getClass().getSimpleName());
    }

    private static String buildKey(SocialAccount account, String operation, List<?> parameters) {
        return String.join(":",
                KEY_PREFIX,
                account.getUserId().toString(),
                account.getId().toString(),
                String.valueOf(account.getUpdatedAt()),
                operation,
                digest(parameters)
        );
    }

    /**
     * Hashes the parameters because the page token is caller-supplied and of unbounded length.
     */
    private static String digest(List<?> parameters) {
        String joined = parameters.stream().map(String::valueOf).collect(Collectors.joining("|"));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(joined.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
