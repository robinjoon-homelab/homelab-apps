CREATE TABLE paper_account (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    revision BIGINT NOT NULL DEFAULT 0 CHECK (revision >= 0),
    encrypted_credentials TEXT,
    connected_at TIMESTAMP WITH TIME ZONE,
    next_check_at TIMESTAMP WITH TIME ZONE,
    account_state TEXT,
    CHECK ((encrypted_credentials IS NULL) = (connected_at IS NULL)),
    CHECK ((revision = 0) = (account_state IS NULL)),
    CHECK (next_check_at IS NULL OR encrypted_credentials IS NOT NULL)
);

INSERT INTO paper_account (id) VALUES (1);

CREATE TABLE paper_event (
    revision BIGINT PRIMARY KEY CHECK (revision > 0),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    details TEXT NOT NULL
);
