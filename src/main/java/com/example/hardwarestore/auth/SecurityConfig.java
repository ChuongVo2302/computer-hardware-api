package com.example.hardwarestore.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Security rules.
 * <p>
 * Phase 1 (now): only API docs are public, everything else needs a login (returns 401).
 * Phase 2: adds the JWT filter, /auth/** endpoints and role rules (CUSTOMER / ADMIN).
 */
@Configuration
public class SecurityConfig {

    private static final String[] PUBLIC_DOCS = {
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs/**",
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // CSRF protects browser sessions that use cookies. We use tokens in a header, so it is not needed.
                .csrf(AbstractHttpConfigurer::disable)
                // No server-side session: every request must prove who it is (with a JWT from Phase 2).
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Turn off the default login page and browser login popup.
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_DOCS).permitAll()
                        // Spring forwards errors to /error; keep it public so error bodies are not hidden by a 401.
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated())
                // Not logged in -> 401 Unauthorized (instead of Spring's default 403).
                .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)));

        return http.build();
    }
}
