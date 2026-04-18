package com.digitalending.extraction.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * JWT-based stateless security matching the platform's existing Spring Security setup.
 * Roles mirror the application-service RBAC model:
 *   LOAN_OFFICER  -  can trigger extractions and submit approvals
 *   UNDERWRITER    -  read-only access to approved extraction results
 *   ADMIN          -  full access
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Actuator / docs  -  internal network only; handled at ALB/network layer in prod
                .requestMatchers("/actuator/**", "/api-docs/**", "/swagger-ui/**").permitAll()
                // Extraction trigger and approval require LOAN_OFFICER or ADMIN
                .requestMatchers(HttpMethod.POST, "/api/v1/extractions/**").hasAnyRole("LOAN_OFFICER", "ADMIN")
                // Read access for underwriters reviewing approved packets
                .requestMatchers(HttpMethod.GET, "/api/v1/extractions/**").hasAnyRole("LOAN_OFFICER", "UNDERWRITER", "ADMIN")
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> {}));

        return http.build();
    }
}
