CREATE TABLE homelab_adapters (
    id VARCHAR(36) PRIMARY KEY,
    slug VARCHAR(64) NOT NULL UNIQUE,
    active BOOLEAN NOT NULL,
    versions TEXT NOT NULL
);

CREATE TABLE homelab_deliveries (
    id VARCHAR(36) PRIMARY KEY,
    next_attempt BIGINT NOT NULL,
    destination TEXT NOT NULL,
    payload TEXT NOT NULL
);

CREATE INDEX homelab_deliveries_due ON homelab_deliveries (next_attempt);
