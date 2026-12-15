package com.vallabank.backend.security;

import com.vallabank.backend.customer.Customer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "customer_credentials")
public class CustomerCredentials {

    // =====================================================
    // 1. ATTRIBUTI PERSISTENTI
    // =====================================================

    @Id
    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "role", nullable = false, length = 20)
    private String role = "CUSTOMER";

    @Column(name = "enabled", nullable = false)
    private boolean enabled = false;

    @Column(name = "credential_version", nullable = false)
    private UUID credentialVersion = UUID.randomUUID();

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    // =====================================================
    // 2. COSTRUTTORI
    // =====================================================

    protected CustomerCredentials() {
        // Costruttore richiesto da JPA
    }

    public CustomerCredentials(
            Customer customer,
            String passwordHash
    ) {

        this.customer = Objects.requireNonNull(
                customer,
                "Customer obbligatorio"
        );

        if (passwordHash == null || passwordHash.isBlank()) {

            throw new IllegalArgumentException(
                    "Password hash obbligatorio"
            );
        }

        this.passwordHash = passwordHash;
    }

    // =====================================================
    // 3. CALLBACK DEL CICLO DI VITA JPA
    // =====================================================

    @PrePersist
    protected void onCreate() {

        OffsetDateTime now =
                OffsetDateTime.now(ZoneOffset.UTC);

        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {

        this.updatedAt =
                OffsetDateTime.now(ZoneOffset.UTC);
    }

    // =====================================================
    // 4. GETTER
    // =====================================================

    public UUID getCustomerId() {
        return customerId;
    }

    public Customer getCustomer() {
        return customer;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getRole() {
        return role;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public UUID getCredentialVersion() {
        return credentialVersion;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    // =====================================================
    // 5. ATTIVAZIONE DELLE CREDENZIALI
    // =====================================================

    public void activate() {

        if (this.enabled) {

            throw new IllegalStateException(
                    "Le credenziali sono gia attive"
            );
        }

        this.enabled = true;
    }

    // =====================================================
    // 6. AGGIORNAMENTO PASSWORD E VERSIONE CREDENZIALI
    // =====================================================

    public void changePasswordHash(String newPasswordHash) {

        if (newPasswordHash == null
                || newPasswordHash.isBlank()) {

            throw new IllegalArgumentException(
                    "Password hash obbligatorio"
            );
        }

        this.passwordHash = newPasswordHash;

        // Una nuova versione rende obsolete le sessioni
        // autenticate con le credenziali precedenti.

        this.credentialVersion = UUID.randomUUID();
    }
}