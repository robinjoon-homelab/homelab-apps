-- 여러 스페이스에 같은 그림을 올려도 내용은 한 번만 저장한다.
CREATE TABLE asset_contents (
    sha256 text PRIMARY KEY,
    bytes bytea NOT NULL
);

-- 이미 압축한 그림이라 다시 압축하지 않는다.
ALTER TABLE asset_contents ALTER COLUMN bytes SET STORAGE EXTERNAL;

CREATE TABLE assets (
    id uuid PRIMARY KEY,
    space_id uuid NOT NULL REFERENCES spaces (id),
    sha256 text NOT NULL REFERENCES asset_contents (sha256),
    format text NOT NULL,
    width integer NOT NULL,
    height integer NOT NULL,
    description text NOT NULL,
    author text NOT NULL,
    client text,
    created_at timestamptz NOT NULL,
    UNIQUE (space_id, sha256)
);

-- 비밀은 해시만 남긴다. 한 번 쓰면 지운다. 연결은 다른 컨텍스트의 표라서 참조를 걸지 않는다.
CREATE TABLE upload_grants (
    secret_hash text PRIMARY KEY,
    space_id uuid NOT NULL REFERENCES spaces (id),
    connection_id uuid NOT NULL,
    description text NOT NULL,
    author text NOT NULL,
    client text,
    expires_at timestamptz NOT NULL
);

CREATE INDEX upload_grants_expiry ON upload_grants (expires_at);
