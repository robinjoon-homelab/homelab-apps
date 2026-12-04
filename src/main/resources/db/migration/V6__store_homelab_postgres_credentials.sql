CREATE TABLE homelab_postgres_credentials (
    id VARCHAR(36) PRIMARY KEY,
    adapter_id VARCHAR(36) NOT NULL,
    account_key VARCHAR(512) NOT NULL,
    encrypted_password TEXT NOT NULL,
    UNIQUE (adapter_id, account_key)
);
