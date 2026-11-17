
CREATE TABLE customer_activation_tokens (

    customer_id UUID PRIMARY KEY,

    token_hash VARCHAR(64) NOT NULL UNIQUE,

    expires_at TIMESTAMPTZ NOT NULL,

    used_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_activation_credentials
        FOREIGN KEY (customer_id)
        REFERENCES customer_credentials(customer_id)
        ON DELETE CASCADE,

    CONSTRAINT chk_activation_token_hash
        CHECK (length(token_hash) = 64),

    CONSTRAINT chk_activation_expiration
        CHECK (expires_at > created_at)
);
