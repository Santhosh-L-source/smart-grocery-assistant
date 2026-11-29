package com.store.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(request -> {
                    var config = new org.springframework.web.cors.CorsConfiguration();
                    config.setAllowedOriginPatterns(java.util.List.of(
                            "http://localhost",
                            "http://localhost:*",
                            "http://127.0.0.1",
                            "http://127.0.0.1:*",
                            "capacitor://localhost",
                            "capacitor://*",
                            "http://capacitor",
                            "https://localhost",
                            "http://10.*",
                            "http://192.168.*",
                            "http://172.*",
                            "*"
                    ));
                    config.setAllowedMethods(java.util.List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH", "HEAD"));
                    config.setAllowedHeaders(java.util.List.of("*"));
                    config.setExposedHeaders(java.util.List.of("*"));
                    config.setAllowCredentials(true);
                    return config;
                }))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"success\":false,\"message\":\"Unauthorized\",\"data\":null}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.getWriter().write("{\"success\":false,\"message\":\"Access denied: Admin role required\",\"data\":null}");
                        })
                )
                .authorizeHttpRequests(auth -> auth
                        // Public frontend web assets and SPA client routes
                        .requestMatchers("/", "/index.html", "/assets/**", "/favicon.ico", "/*.svg", "/*.png", "/*.ico", "/*.json", "/error").permitAll()
                        .requestMatchers("/login", "/admin", "/admin/**", "/billing", "/billing/**", "/scanner", "/inventory", "/products").permitAll()
                        // Public API endpoints
                        .requestMatchers("/api/auth/**").permitAll()
                        .requestMatchers("/api/health").permitAll()
                        .requestMatchers("/api/uploads/**").permitAll()
                        // Admin-only endpoints
                        .requestMatchers(HttpMethod.POST, "/api/products/*/price-update").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/products/*/reactivate").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/products/*/images/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/products/*/images/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/products").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/products/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/products/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/inventory/adjust").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/voice/confirm-price-update").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/voice/parse-product").hasRole("ADMIN")
                        .requestMatchers("/api/dashboard/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/sales").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/recognition/corrections/pending").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/recognition/corrections/*/approve").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/recognition/corrections/*/reject").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/recognition/calibration").hasRole("ADMIN")
                        // Authenticated API endpoints (STAFF & ADMIN)
                        .requestMatchers("/api/recognition/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/images/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/products/*/images").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/products/*/primary-image").authenticated()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
