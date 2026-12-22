package com.crewmate.social.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.resource.Delay;
import io.netty.resolver.DefaultAddressResolverGroup;
import org.springframework.boot.data.redis.autoconfigure.ClientResourcesBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Tunes the Redis client for an optional cache. By default Lettuce queues commands while disconnected,
 * so every request would wait for the full command timeout, and backs off for up to 30 seconds
 * between reconnect attempts. Its DNS resolver also caches addresses for the record's own TTL (10 minutes
 * in Docker), which would keep it dialling the old address after Redis restarts on a new one.
 */
@Configuration
public class RedisClientConfig {

    private static final Duration MIN_RECONNECT_DELAY = Duration.ofMillis(100);
    private static final Duration MAX_RECONNECT_DELAY = Duration.ofSeconds(3);

    @Bean
    public LettuceClientOptionsBuilderCustomizer failFastWhileDisconnected() {
        return options -> options.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }

    @Bean
    public ClientResourcesBuilderCustomizer reconnectPromptly() {
        return resources -> resources
                .reconnectDelay(Delay.exponential(
                        MIN_RECONNECT_DELAY, MAX_RECONNECT_DELAY, 2, TimeUnit.MILLISECONDS))
                .addressResolverGroup(DefaultAddressResolverGroup.INSTANCE);
    }
}
