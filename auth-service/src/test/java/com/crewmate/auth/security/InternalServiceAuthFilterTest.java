package com.crewmate.auth.security;

import com.crewmate.auth.config.InternalAuthProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class InternalServiceAuthFilterTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void grantsInternalRoleWhenSecretMatches() throws ServletException, IOException {
        InternalServiceAuthFilter filter = new InternalServiceAuthFilter(
                new InternalAuthProperties("super-secret-internal-key-at-least-32-bytes")
        );
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/internal/users/123/email");
        request.addHeader(InternalServiceAuthFilter.INTERNAL_SECRET_HEADER, "super-secret-internal-key-at-least-32-bytes");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_INTERNAL_SERVICE");
        verify(chain).doFilter(request, response);
    }

    @Test
    void rejectsRequestsWhenConfiguredSecretIsBlank() throws ServletException, IOException {
        InternalServiceAuthFilter filter = new InternalServiceAuthFilter(new InternalAuthProperties("   "));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/internal/users/123/email");
        request.addHeader(InternalServiceAuthFilter.INTERNAL_SECRET_HEADER, "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(chain).doFilter(request, response);
    }
}
