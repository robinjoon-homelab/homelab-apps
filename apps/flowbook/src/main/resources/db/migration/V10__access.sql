-- 토큰과 코드는 SHA-256 해시로만 저장한다. 원문이 유출되지 않도록 원문을 담는 열을 만들지 않는다.
CREATE TABLE web_sessions (
    token_hash TEXT PRIMARY KEY,
    login TEXT NOT NULL,
    last_used_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE oauth_clients (
    client_id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    redirect_uris TEXT[] NOT NULL,
    registered_at TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ON oauth_clients (last_used_at);

-- 승인하면 approver부터 code_hash까지 채운다. 교환한 뒤에도 code_hash를 남겨서 같은 코드를 다시 쓰는 요청을 알아본다.
-- spaces가 NULL이면 모든 스페이스다. 승인하기 전에도 NULL이므로 decision과 함께 읽는다.
CREATE TABLE authorization_requests (
    id UUID PRIMARY KEY,
    client_id TEXT NOT NULL REFERENCES oauth_clients (client_id),
    redirect_uri TEXT NOT NULL,
    state TEXT,
    code_challenge TEXT NOT NULL,
    requested_permission TEXT CHECK (requested_permission IN ('READ', 'COMMENT', 'EDIT')),
    decision TEXT NOT NULL CHECK (decision IN ('PENDING', 'APPROVED', 'DENIED', 'EXCHANGED')),
    approver TEXT,
    permission TEXT CHECK (permission IN ('READ', 'COMMENT', 'EDIT')),
    spaces UUID[] CHECK (cardinality(spaces) > 0),
    code_hash TEXT UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    CHECK ((decision IN ('APPROVED', 'EXCHANGED')) = (approver IS NOT NULL AND permission IS NOT NULL AND code_hash IS NOT NULL))
);

-- 만료된 요청과 오래 쓰지 않은 클라이언트를 찾아 지울 때 쓴다.
CREATE INDEX ON authorization_requests (expires_at);
CREATE INDEX ON authorization_requests (client_id);

-- 스페이스는 다른 업무 영역이 소유하므로 외래 키 없이 ID만 저장한다. spaces가 NULL이면 모든 스페이스다.
CREATE TABLE connections (
    id UUID PRIMARY KEY,
    login TEXT NOT NULL,
    client_id TEXT NOT NULL,
    client_name TEXT NOT NULL,
    client_host TEXT,
    permission TEXT NOT NULL CHECK (permission IN ('READ', 'COMMENT', 'EDIT')),
    spaces UUID[] CHECK (cardinality(spaces) > 0),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    last_used_at TIMESTAMPTZ,
    access_hash TEXT NOT NULL UNIQUE,
    access_expires_at TIMESTAMPTZ NOT NULL,
    refresh_hash TEXT NOT NULL UNIQUE
);

CREATE INDEX ON connections (client_id);
