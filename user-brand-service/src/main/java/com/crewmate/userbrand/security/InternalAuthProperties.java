package com.crewmate.userbrand.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for trusted internal service-to-service authentication.
 */
@Component
@ConfigurationProperties(prefix = "crewmate.internal")
public class InternalAuthProperties {

    private String secret;

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }
}
