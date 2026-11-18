
CREATE SEQUENCE demo_account_number_seq
    AS BIGINT
    START WITH 1
    INCREMENT BY 1
    MINVALUE 1
    MAXVALUE 999999999999
    NO CYCLE;

CREATE TABLE customer_account_opening_requests (
    customer_id UUID NOT NULL,
    idempotency_key UUID NOT NULL,
    account_id UUID NOT NULL,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_customer_account_opening_requests
        PRIMARY KEY (customer_id, idempotency_key),

    CONSTRAINT fk_account_opening_customer
        FOREIGN KEY (customer_id)
        REFERENCES customers(id),

    CONSTRAINT fk_account_opening_account
        FOREIGN KEY (account_id)
        REFERENCES accounts(id),

    CONSTRAINT uk_account_opening_account
        UNIQUE (account_id)
);
