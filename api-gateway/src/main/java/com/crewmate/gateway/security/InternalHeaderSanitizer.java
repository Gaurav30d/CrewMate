package com.crewmate.gateway.security;

import org.springframework.cloud.gateway.server.mvc.filter.HttpHeadersFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.ServerRequest;

import java.util.List;
import java.util.Locale;

/**
 * Strips service-to-service trust headers from every proxied request so external callers can never
 * impersonate an internal service or another user. Applied globally rather than per route so a new
 * route cannot forget it.
 */
@Component
public class InternalHeaderSanitizer implements HttpHeadersFilter.RequestHttpHeadersFilter {

    private static final List<String> RESERVED_PREFIXES = List.of("x-internal-", "x-delegated-", "x-user-");

    @Override
    public HttpHeaders apply(HttpHeaders input, ServerRequest request) {
        HttpHeaders sanitized = new HttpHeaders();
        input.forEach((name, values) -> {
            if (!isReserved(name)) {
                sanitized.addAll(name, values);
            }
        });
        return sanitized;
    }

    private static boolean isReserved(String headerName) {
        String normalized = headerName.toLowerCase(Locale.ROOT);
        return RESERVED_PREFIXES.stream().anyMatch(normalized::startsWith);
    }
}
