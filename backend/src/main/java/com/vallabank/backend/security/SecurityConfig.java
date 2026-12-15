package com.vallabank.backend.security;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // =====================================================
    // 1. CONFIGURAZIONE DELLA SICUREZZA HTTP
    // =====================================================

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CustomerCredentialsRepository credentialsRepository
    ) throws Exception {

        HttpStatusEntryPoint unauthorizedEntryPoint =
                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED);

        http

            // =================================================
            // 2. AUTORIZZAZIONE DELLE RICHIESTE
            // =================================================

            .authorizeHttpRequests(auth -> auth

                .requestMatchers(
                    HttpMethod.GET,
                    "/api/auth/csrf"
                ).permitAll()

                .requestMatchers(
                    HttpMethod.POST,
                    "/api/auth/login",
                    "/api/onboarding/register",
                    "/api/onboarding/activate",
                    "/api/auth/password/forgot",
                    "/api/auth/password/reset"
                ).permitAll()

                .requestMatchers("/api/**")
                    .hasRole("CUSTOMER")

                .anyRequest().denyAll()
            )

            // =================================================
            // 3. PROTEZIONE CSRF
            // =================================================

            .csrf(csrf -> csrf

                .csrfTokenRepository(
                    new HttpSessionCsrfTokenRepository()
                )

                .ignoringRequestMatchers(
                    "/api/onboarding/register",
                    "/api/onboarding/activate",
                    "/api/auth/password/forgot",
                    "/api/auth/password/reset"
                )
            )

            // =================================================
            // 4. GESTIONE DELLE SESSIONI
            // =================================================

            .sessionManagement(session -> session

                .sessionCreationPolicy(
                    SessionCreationPolicy.IF_REQUIRED
                )

                .sessionFixation(fixation ->
                    fixation.changeSessionId()
                )
            )

            // =================================================
            // 5. GESTIONE DELLE RISPOSTE NON AUTENTICATE
            // =================================================

            .exceptionHandling(exceptions -> exceptions

                .authenticationEntryPoint(
                    unauthorizedEntryPoint
                )
            )

            // =================================================
            // 6. DISABILITAZIONE DEL REQUEST CACHE
            // =================================================

            .requestCache(cache -> cache.disable())

            // =================================================
            // 7. COMPATIBILITA' HTTP BASIC
            // =================================================

            .httpBasic(basic -> basic

                .authenticationEntryPoint(
                    unauthorizedEntryPoint
                )
            )

            // =================================================
            // 8. LOGIN TRAMITE SESSIONE
            // =================================================

            .formLogin(form -> form

                .loginPage("/login")

                .loginProcessingUrl("/api/auth/login")

                .usernameParameter("email")

                .passwordParameter("password")

                .successHandler(
                    (request, response, authentication) -> {

                        response.setStatus(
                            HttpServletResponse.SC_NO_CONTENT
                        );
                    }
                )

                .failureHandler(
                    (request, response, exception) -> {

                        response.setStatus(
                            HttpServletResponse.SC_UNAUTHORIZED
                        );
                    }
                )
            )

            // =================================================
            // 9. CONFIGURAZIONE DEL LOGOUT
            // =================================================

            .logout(logout -> logout

                .logoutUrl("/api/auth/logout")

                .invalidateHttpSession(true)

                .clearAuthentication(true)

                .deleteCookies("JSESSIONID")

                .logoutSuccessHandler(
                    (request, response, authentication) -> {

                        response.setStatus(
                            HttpServletResponse.SC_NO_CONTENT
                        );
                    }
                )
            );

        // =====================================================
        // 10. VALIDAZIONE DELLE SESSIONI AUTENTICATE
        // =====================================================

        http.addFilterBefore(
                new SessionValidationFilter(
                        credentialsRepository
                ),
                AuthorizationFilter.class
        );

        return http.build();
    }

    // =====================================================
    // 11. PASSWORD ENCODER
    // =====================================================

    @Bean
    public PasswordEncoder passwordEncoder() {

        return PasswordEncoderFactories
                .createDelegatingPasswordEncoder();
    }
}