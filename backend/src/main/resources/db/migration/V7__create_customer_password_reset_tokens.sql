
CREATE TABLE customer_password_reset_tokens (
    customer_id UUID PRIMARY KEY,

    token_hash VARCHAR(64) NOT NULL UNIQUE,

    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_password_reset_credentials
        FOREIGN KEY (customer_id)
        REFERENCES customer_credentials(customer_id)
        ON DELETE CASCADE,

    CONSTRAINT chk_password_reset_hash
        CHECK (length(token_hash) = 64),

    CONSTRAINT chk_password_reset_expiration
        CHECK (expires_at > created_at)
);

CREATE INDEX idx_password_reset_expiration
    ON customer_password_reset_tokens(expires_at);
