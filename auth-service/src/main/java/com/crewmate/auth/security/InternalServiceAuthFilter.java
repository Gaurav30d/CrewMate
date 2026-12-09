package com.crewmate.auth.security;

import com.crewmate.auth.config.InternalAuthProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Authenticates internal service-to-service HTTP calls using a shared secret header.
 */
public class InternalServiceAuthFilter extends OncePerRequestFilter {

    public static final String INTERNAL_SECRET_HEADER = "X-Internal-Secret";

    private static final Logger log = LoggerFactory.getLogger(InternalServiceAuthFilter.class);
    private static final int RECOMMENDED_MIN_SECRET_BYTES = 32;

    private final byte[] expectedSecretBytes;
    private final boolean configured;

    public InternalServiceAuthFilter(InternalAuthProperties internalAuthProperties) {
        String configuredSecret = internalAuthProperties != null ? internalAuthProperties.secret() : null;
        if (configuredSecret == null || configuredSecret.isBlank()) {
            this.expectedSecretBytes = new byte[0];
            this.configured = false;
            log.warn("INTERNAL_SERVICE_SECRET is not configured; /api/internal/** endpoints will reject all requests");
        } else {
            this.expectedSecretBytes = configuredSecret.getBytes(StandardCharsets.UTF_8);
            this.configured = true;
            if (this.expectedSecretBytes.length < RECOMMENDED_MIN_SECRET_BYTES) {
                log.warn("INTERNAL_SERVICE_SECRET is shorter than {} bytes; use a stronger secret in production",
                        RECOMMENDED_MIN_SECRET_BYTES);
            }
        }
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!configured) {
            SecurityContextHolder.clearContext();
            filterChain.doFilter(request, response);
            return;
        }

        String providedSecret = request.getHeader(INTERNAL_SECRET_HEADER);
        if (providedSecret != null && !providedSecret.isBlank()) {
            byte[] providedBytes = providedSecret.getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(expectedSecretBytes, providedBytes)) {
                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                        "internal-service",
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_INTERNAL_SERVICE"))
                );
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } else {
                SecurityContextHolder.clearContext();
            }
        } else {
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}
