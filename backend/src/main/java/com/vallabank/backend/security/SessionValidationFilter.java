package com.vallabank.backend.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.dao.DataAccessException;

import org.springframework.security.core.Authentication;

import org.springframework.security.core.context
        .SecurityContextHolder;

import org.springframework.security.web.authentication.logout
        .SecurityContextLogoutHandler;

import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public class SessionValidationFilter
        extends OncePerRequestFilter {

    // =====================================================
    // 1. DIPENDENZE
    // =====================================================

    private final CustomerCredentialsRepository
            credentialsRepository;

    private final SecurityContextLogoutHandler logoutHandler =
            new SecurityContextLogoutHandler();

    public SessionValidationFilter(
            CustomerCredentialsRepository credentialsRepository
    ) {

        this.credentialsRepository = credentialsRepository;
    }

    // =====================================================
    // 2. VALIDAZIONE DELL'IDENTITA' AUTENTICATA
    // =====================================================

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        Authentication authentication =
                SecurityContextHolder
                        .getContext()
                        .getAuthentication();

        // Le richieste anonime proseguono verso
        // i normali controlli di Spring Security.

        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal()
                        instanceof CustomerPrincipal principal)) {

            filterChain.doFilter(request, response);

            return;
        }

        // =================================================
        // 3. VERIFICA DELLE CREDENZIALI CORRENTI
        // =================================================

        boolean valid;

        try {

            valid = credentialsRepository
                    .findByCustomer_Email(
                            principal.getUsername()
                    )
                    .filter(CustomerCredentials::isEnabled)
                    .map(credentials ->

                            principal.getCredentialVersion()
                                    .equals(
                                            credentials
                                                .getCredentialVersion()
                                    )
                    )
                    .orElse(false);

        } catch (DataAccessException exception) {

            // Se il database non consente di verificare
            // le credenziali, non autorizziamo la richiesta.

            response.setStatus(
                    HttpServletResponse.SC_SERVICE_UNAVAILABLE
            );

            return;
        }

        // =================================================
        // 4. REVOCA DELLA SESSIONE
        // =================================================

        if (!valid) {

            logoutHandler.logout(
                    request,
                    response,
                    authentication
            );

            response.setStatus(
                    HttpServletResponse.SC_UNAUTHORIZED
            );

            return;
        }

        // =================================================
        // 5. PROSEGUIMENTO DELLA RICHIESTA
        // =================================================

        filterChain.doFilter(request, response);
    }
}