package com.example.hardwarestore.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Security rules.
 * <ul>
 *   <li>Public: API docs, the health check (GET /actuator/health), /api/v1/auth/** (register, login, refresh, logout), reading the catalog
 *       (GET on categories, brands, products) and the payment provider's webhook.</li>
 *   <li>ADMIN only: /api/v1/admin/** and changing the catalog (POST/PUT/PATCH/DELETE on categories, brands, products).</li>
 *   <li>CUSTOMER only: /api/v1/cart/**, /api/v1/orders/** and /api/v1/payments/** (admins manage the shop, they don't shop;
 *       they see all orders under /api/v1/admin/orders).</li>
 *   <li>Everything else: any logged-in user.</li>
 * </ul>
 * Login state comes only from the JWT access token (see {@link JwtAuthFilter}); there are no server sessions.
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] PUBLIC_DOCS = {
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs/**",
    };

    private static final String[] CATALOG = {
            "/api/v1/categories/**",
            "/api/v1/brands/**",
            "/api/v1/products/**",
    };

    private final JwtService jwtService;
    private final SecurityErrorHandler securityErrorHandler;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // CSRF protects browser sessions that use cookies. We use tokens in a header, so it is not needed.
                .csrf(AbstractHttpConfigurer::disable)
                // No server-side session: every request must prove who it is with a JWT.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Turn off the default login page and browser login popup.
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PUBLIC_DOCS).permitAll()
                        // Spring forwards errors to /error; keep it public so error bodies are not hidden by a 401.
                        .requestMatchers("/error").permitAll()
                        // Health check for Docker / load balancers; shows only UP or DOWN.
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        // Rules are checked top to bottom: anyone may read the catalog, only ADMIN may change it.
                        .requestMatchers(HttpMethod.GET, CATALOG).permitAll()
                        .requestMatchers(CATALOG).hasRole("ADMIN")
                        // The payment provider has no JWT; the webhook checks the provider's own proof instead.
                        .requestMatchers(HttpMethod.POST, "/api/v1/payments/webhook").permitAll()
                        .requestMatchers("/api/v1/cart/**", "/api/v1/orders/**", "/api/v1/payments/**")
                        .hasRole("CUSTOMER")
                        .anyRequest().authenticated())
                // Read the JWT before Spring's own login filter would run.
                .addFilterBefore(new JwtAuthFilter(jwtService), UsernamePasswordAuthenticationFilter.class)
                // Not logged in -> 401, wrong role -> 403, both with our JSON error body.
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(securityErrorHandler)
                        .accessDeniedHandler(securityErrorHandler));
        return http.build();
    }

    /** BCrypt: slow on purpose and salted, so stolen hashes are hard to crack. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
