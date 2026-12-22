package com.crewmate.userbrand.config;

import com.crewmate.userbrand.security.InternalAuthProperties;
import com.crewmate.userbrand.security.InternalServiceAuthFilter;
import com.crewmate.userbrand.security.RestAuthenticationEntryPoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * Security configuration separating internal service endpoints (shared secret auth)
 * from creator endpoints (stateless JWT bearer-token authentication).
 */
@Configuration
public class SecurityConfig {

        @Bean
        @Order(1)
        public SecurityFilterChain internalSecurityFilterChain(
                        HttpSecurity http,
                        InternalAuthProperties internalAuthProperties,
                        RestAuthenticationEntryPoint authenticationEntryPoint,
                        ObjectMapper objectMapper) throws Exception {
                return http
                                .securityMatcher("/api/internal/**")
                                .csrf(AbstractHttpConfigurer::disable)
                                .sessionManagement(session -> session
                                                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                                .authorizeHttpRequests(auth -> auth
                                                .anyRequest().hasRole("INTERNAL_SERVICE"))
                                .exceptionHandling(exceptions -> exceptions
                                                .authenticationEntryPoint(authenticationEntryPoint))
                                .addFilterBefore(
                                                new InternalServiceAuthFilter(internalAuthProperties, objectMapper),
                                                UsernamePasswordAuthenticationFilter.class)
                                .build();
        }

        @Bean
        @Order(2)
        public SecurityFilterChain securityFilterChain(
                        HttpSecurity http,
                        RestAuthenticationEntryPoint authenticationEntryPoint) throws Exception {
                return http
                                // CSRF is disabled because this service is a stateless REST API using Bearer
                                // tokens rather than cookies.
                                .csrf(AbstractHttpConfigurer::disable)
                                .sessionManagement(session -> session
                                                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                                .authorizeHttpRequests(auth -> auth
                                                .requestMatchers(HttpMethod.GET, "/actuator/health/**").permitAll()
                                                .anyRequest().authenticated())
                                .exceptionHandling(exceptions -> exceptions
                                                .authenticationEntryPoint(authenticationEntryPoint))
                                .oauth2ResourceServer(oauth2 -> oauth2
                                                .authenticationEntryPoint(authenticationEntryPoint)
                                                .jwt(Customizer.withDefaults()))
                                .build();
        }
}
