CREATE SCHEMA adapter_output;

CREATE TABLE homelab_output_tables (
    table_name VARCHAR(63) PRIMARY KEY,
    table_token VARCHAR(36) NOT NULL UNIQUE,
    columns_json TEXT NOT NULL
);
