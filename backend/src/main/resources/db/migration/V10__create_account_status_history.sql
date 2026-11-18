
CREATE TABLE account_status_history (

    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    account_id UUID NOT NULL,

    actor_customer_id UUID NOT NULL,

    old_status VARCHAR(20) NOT NULL,

    new_status VARCHAR(20) NOT NULL,

    occurred_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_status_history_account
        FOREIGN KEY (account_id)
        REFERENCES accounts(id),

    CONSTRAINT fk_status_history_actor
        FOREIGN KEY (actor_customer_id)
        REFERENCES customers(id),

    CONSTRAINT chk_status_history_transition
        CHECK (
            (old_status = 'ACTIVE'
                AND new_status IN ('BLOCKED', 'CLOSED'))
            OR
            (old_status = 'BLOCKED'
                AND new_status = 'ACTIVE')
        )
);

CREATE INDEX idx_account_status_history_timeline
    ON account_status_history (
        account_id,
        occurred_at DESC,
        id DESC
    );
