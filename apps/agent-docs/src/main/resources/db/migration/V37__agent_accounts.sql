CREATE TABLE agent_accounts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    display_name VARCHAR(100) NOT NULL,
    manage_global_library BOOLEAN NOT NULL,
    UNIQUE (user_id, id)
);

CREATE TABLE agent_clients (
    user_id UUID NOT NULL,
    client_key VARCHAR(500) NOT NULL,
    account_id UUID NOT NULL,
    PRIMARY KEY (user_id, client_key),
    FOREIGN KEY (user_id, account_id) REFERENCES agent_accounts(user_id, id)
);

CREATE TABLE agent_spaces (
    account_id UUID NOT NULL REFERENCES agent_accounts(id),
    space_id UUID NOT NULL,
    grant_scope VARCHAR(10) NOT NULL CHECK (grant_scope IN ('READ', 'COMMENT', 'EDIT')),
    PRIMARY KEY (account_id, space_id)
);

-- 연결 수명과 액세스 토큰 수명은 다르다. 등록 ID가 다른 클라이언트와 스크립트는 자동으로 합치지 않는다.
CREATE TABLE initial_agent_sessions AS
SELECT id, user_id, client_name, grant_scope, manage_global_library,
       CASE WHEN kind = 'AGENT' AND client_id IS NOT NULL THEN client_id
            ELSE CONCAT('script:', CAST(id AS VARCHAR(36))) END AS client_key
FROM connections WHERE revoked_at IS NULL AND expires_at > CURRENT_TIMESTAMP;

INSERT INTO agent_accounts (id, user_id, display_name, manage_global_library)
SELECT id, user_id, client_name, library FROM (
    SELECT id, user_id, client_name,
           BOOL_OR(manage_global_library) OVER (PARTITION BY user_id, client_key) AS library,
           ROW_NUMBER() OVER (PARTITION BY user_id, client_key ORDER BY id) AS ordinal
    FROM initial_agent_sessions
) ranked WHERE ordinal = 1;

INSERT INTO agent_clients (user_id, client_key, account_id)
SELECT s.user_id, s.client_key, a.id FROM initial_agent_sessions s JOIN agent_accounts a ON a.id = s.id;

INSERT INTO agent_spaces (account_id, space_id, grant_scope)
SELECT c.account_id, p.space_id,
       CASE MAX(CASE s.grant_scope WHEN 'EDIT' THEN 3 WHEN 'COMMENT' THEN 2 ELSE 1 END)
           WHEN 3 THEN 'EDIT' WHEN 2 THEN 'COMMENT' ELSE 'READ' END
FROM initial_agent_sessions s
JOIN agent_clients c ON c.user_id = s.user_id AND c.client_key = s.client_key
JOIN connection_spaces p ON p.connection_id = s.id
GROUP BY c.account_id, p.space_id;

DROP TABLE initial_agent_sessions;

-- 계정 권한 이관을 마친 뒤에만 연결·인가 요청에 중복된 권한을 제거한다.
DROP TABLE connection_spaces;
ALTER TABLE connections DROP CONSTRAINT ck_connections_scope;
ALTER TABLE connections DROP COLUMN grant_scope;
ALTER TABLE connections DROP COLUMN manage_global_library;
ALTER TABLE authorization_requests DROP COLUMN granted_scope;
ALTER TABLE authorization_requests DROP COLUMN granted_spaces;
ALTER TABLE authorization_requests DROP COLUMN manage_global_library;
