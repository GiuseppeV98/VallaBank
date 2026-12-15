package com.vallabank.backend.security;

import org.springframework.security.core.authority
        .SimpleGrantedAuthority;

import org.springframework.security.core.userdetails.User;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class CustomerPrincipal extends User {

    private static final long serialVersionUID = 1L;

    private final UUID credentialVersion;

    public CustomerPrincipal(
            String email,
            String passwordHash,
            String role,
            boolean enabled,
            UUID credentialVersion
    ) {

        super(
                email,
                passwordHash,
                enabled,
                true,
                true,
                true,
                List.of(
                        new SimpleGrantedAuthority(
                                "ROLE_" + role
                        )
                )
        );

        this.credentialVersion =
                Objects.requireNonNull(credentialVersion);
    }

    public UUID getCredentialVersion() {

        return credentialVersion;
    }
}