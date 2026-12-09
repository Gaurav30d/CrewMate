package com.crewmate.content.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduled background jobs unless explicitly disabled (for example in isolated unit/MVC tests).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(value = "crewmate.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
