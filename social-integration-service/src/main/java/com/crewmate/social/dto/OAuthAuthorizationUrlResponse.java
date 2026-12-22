package com.crewmate.social.dto;

/**
 * Provider consent page that a browser client should navigate to.
 */
public record OAuthAuthorizationUrlResponse(
        String authorizationUrl
) {
}
