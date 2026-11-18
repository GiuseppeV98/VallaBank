
CREATE TABLE security_audit_events (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    event_type VARCHAR(60) NOT NULL,

    http_status INTEGER NOT NULL,

    created_at TIMESTAMPTZ NOT NULL
        DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_security_audit_status
        CHECK (http_status BETWEEN 100 AND 599)
);

CREATE INDEX idx_security_audit_created_at
    ON security_audit_events(created_at);
